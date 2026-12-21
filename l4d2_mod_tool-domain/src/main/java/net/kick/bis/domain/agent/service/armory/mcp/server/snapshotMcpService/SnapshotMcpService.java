package net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 ISnapshotService（快照列表、创建、改名、详情、恢复计划与恢复执行）包装成 AI 可调用的 @Tool 方法。
 * 不暴露：snapshotRoot()（内部目录路径，不供模型直接操作磁盘）、detach()/attach()（回收站内部生命周期钩子，绕过回收站会破坏索引一致性；
 *        删除快照请走 recycleBinMcpService 的 trashSnapshotToRecycleBin）。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 snapshotMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.converter.SnapshotMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj.McpSnapshotListResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj.McpSnapshotRestorePlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj.McpSnapshotRestoreResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj.McpSnapshotSummary;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestorePlan;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreResult;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.domain.snapshot.service.ISnapshotService;
import net.kick.bis.types.enums.SnapshotSortEnum;
import net.kick.bis.types.enums.SnapshotTypeEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Mod 快照本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "Mod 快照", summary = "创建、管理、查看并恢复 Mod 快照")
@Service
@RequiredArgsConstructor
public class SnapshotMcpService {

    private final ISnapshotService snapshotService;
    private final IConfigStore configStore;

    /**
     * 列出快照。
     */
    @Tool(name = "listSnapshots",
            description = "列出 Mod 快照（最多返回 100 条）：返回快照 ID、名称、类型（filename 仅文件名快照 / full 完整文件快照）、创建/更新时间、"
                    + "条目数、占用字节数、是否含 addonlist.txt、是否损坏；损坏的快照以 corrupt=true 返回而不会整体失败。"
                    + "可按 sort=name / createdAt / updatedAt 排序（传 sort 时 ascending 默认 true）；不传 sort 按创建时间倒序（最新在前）。"
                    + "只读。改名、恢复计划、恢复、删除快照前先用本工具拿到快照 id。")
    public McpSnapshotListResult listSnapshots(
            @ToolParam(required = false, description = "排序字段：name / createdAt / updatedAt；不传按创建时间倒序")
            String sort,
            @ToolParam(required = false, description = "排序方向：true 正序，false 倒序；省略为 true（仅传了 sort 时生效）")
            Boolean ascending) {
        List<SnapshotSummary> snapshots;
        if (sort == null || sort.isBlank()) {
            snapshots = snapshotService.list();
        } else {
            snapshots = snapshotService.list(SnapshotSortEnum.fromValue(sort.trim()), ascending == null || ascending);
        }
        log.info("[Tool] listSnapshots sort={}, count={}", sort, snapshots == null ? 0 : snapshots.size());
        return SnapshotMcpConverter.toListResult(snapshots);
    }

    /**
     * 创建快照。
     */
    @Tool(name = "createSnapshot",
            description = "用当前已配置的 addons 目录创建 Mod 快照：type=filename（默认，仅记录根目录 VPK 文件名，快、占用小）或 full（完整文件："
                    + "把 VPK、同名图片/meta 与 addonlist.txt 打包进 payload.zip，可还原文件内容）；name 会被清洗非法字符并限制长度（中文等字符可能被替换）。"
                    + "写操作：仅在用户明确要求创建/备份快照时调用。创建是原子的，失败不会留下半成品；full 快照会读取并写入较大数据。")
    public McpSnapshotSummary createSnapshot(
            @ToolParam(description = "快照名称，例如「改 Mod 前备份」")
            String name,
            @ToolParam(required = false, description = "快照类型：filename（仅文件名，默认）或 full（完整文件）；不传默认 filename")
            String type) {
        requireNotBlank(name, "name");
        SnapshotTypeEnum typeEnum = parseType(type);
        Path addonsRoot = AddonDirMcpSupport.requireAddonsDir(configStore);
        SnapshotSummary summary = snapshotService.create(addonsRoot, name.trim(), typeEnum);
        log.info("[Tool] createSnapshot id={}, name={}, type={}",
                summary == null ? null : summary.getId(), name, typeEnum.getValue());
        return SnapshotMcpConverter.toSummary(summary);
    }

    /**
     * 重命名快照。
     */
    @Tool(name = "renameSnapshot",
            description = "修改快照名称（只更新快照清单里的名称，不移动目录、不改快照内容）；新名称会被清洗非法字符。"
                    + "写操作：仅在用户明确要求给快照改名时调用，id 取自 listSnapshots。返回更新后的快照摘要。")
    public McpSnapshotSummary renameSnapshot(
            @ToolParam(description = "快照 ID，取自 listSnapshots 返回的 snapshots[].id")
            String id,
            @ToolParam(description = "新的快照名称")
            String name) {
        requireNotBlank(id, "id");
        requireNotBlank(name, "name");
        snapshotService.rename(id.trim(), name.trim());
        SnapshotSummary summary = snapshotService.summaryOf(id.trim());
        log.info("[Tool] renameSnapshot id={}, name={}", id, name);
        return SnapshotMcpConverter.toSummary(summary);
    }

    /**
     * 查看单个快照摘要。
     */
    @Tool(name = "getSnapshotDetail",
            description = "读取单个快照的摘要信息（不移动目录）：类型、名称、创建/更新时间、条目数、占用字节数、是否含 addonlist.txt、是否损坏。"
                    + "只读；id 取自 listSnapshots。")
    public McpSnapshotSummary getSnapshotDetail(
            @ToolParam(description = "快照 ID，取自 listSnapshots 返回的 snapshots[].id")
            String id) {
        requireNotBlank(id, "id");
        SnapshotSummary summary = snapshotService.summaryOf(id.trim());
        log.info("[Tool] getSnapshotDetail id={}", id);
        return SnapshotMcpConverter.toSummary(summary);
    }

    /**
     * 生成恢复计划（只读预检）。
     */
    @Tool(name = "planSnapshotRestore",
            description = "生成快照恢复计划（只读比对，不修改任何文件）：逐条列出将执行的动作（enable 启用 / disable 禁用 / restore 还原内容 / "
                    + "skip 跳过 / missing 缺失）、动作数量汇总、阻断项 blockers、警告项 warnings 及是否可执行 executable；"
                    + "使用当前已配置的 addons 目录。恢复前建议先调用本工具，有阻断项时 restoreSnapshot 会被拒绝执行。")
    public McpSnapshotRestorePlan planSnapshotRestore(
            @ToolParam(description = "快照 ID，取自 listSnapshots 返回的 snapshots[].id")
            String id) {
        requireNotBlank(id, "id");
        Path addonsRoot = AddonDirMcpSupport.requireAddonsDir(configStore);
        SnapshotRestorePlan plan = snapshotService.plan(addonsRoot, id.trim());
        log.info("[Tool] planSnapshotRestore id={}, executable={}", id,
                plan == null ? null : plan.isExecutable());
        return SnapshotMcpConverter.toPlan(plan);
    }

    /**
     * 执行快照恢复。
     */
    @Tool(name = "restoreSnapshot",
            description = "按快照恢复当前 addons 目录：启用/禁用或还原 VPK 与伴随文件，full 类型还可能覆盖 addonlist.txt；执行前会把将被覆盖的文件备份到 "
                    + ".restore-backup，任一步失败会逆序回滚；存在阻断项时拒绝执行。写操作（移动/覆盖 addons 文件）：仅在用户明确要求恢复该快照时调用，"
                    + "且建议先 planSnapshotRestore 并向用户说明影响；恢复不删除快照本身。")
    public McpSnapshotRestoreResult restoreSnapshot(
            @ToolParam(description = "快照 ID，取自 listSnapshots 返回的 snapshots[].id")
            String id) {
        requireNotBlank(id, "id");
        Path addonsRoot = AddonDirMcpSupport.requireAddonsDir(configStore);
        SnapshotRestoreResult result = snapshotService.restore(addonsRoot, id.trim());
        log.info("[Tool] restoreSnapshot id={}, enabled={}, disabled={}, restored={}, missing={}", id,
                result == null ? null : result.getEnabled(),
                result == null ? null : result.getDisabled(),
                result == null ? null : result.getRestored(),
                result == null ? null : result.getMissing());
        return SnapshotMcpConverter.toRestoreResult(result);
    }

    private static SnapshotTypeEnum parseType(String type) {
        if (type == null || type.isBlank()) {
            return SnapshotTypeEnum.FILENAME;
        }
        String value = type.trim().toLowerCase(Locale.ROOT);
        if (!"filename".equals(value) && !"full".equals(value)) {
            throw new IllegalArgumentException("未知的快照类型：" + type + "；可选值：filename（仅文件名）/ full（完整文件）");
        }
        return SnapshotTypeEnum.fromValue(value);
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}