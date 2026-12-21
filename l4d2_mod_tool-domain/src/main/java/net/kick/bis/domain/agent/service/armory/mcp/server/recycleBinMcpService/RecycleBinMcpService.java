package net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IRecycleBinService（回收站两阶段删除：移入回收站、查看、恢复计划/恢复、彻底删除）包装成 AI 可调用的 @Tool 方法。
 * 说明：recycleRoot() 是内部目录路径不暴露；purgeExpired(retentionDays) 是后台按保留天数自动清理策略，不单独暴露给模型，
 *      避免模型随手传天数批量永久删除（需要清理可先 listRecycleItems 再按 id 调 purgeRecycleItems）。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 recycleBinMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.converter.RecycleMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleItemDetail;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleListResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleRestorePlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleRestoreResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemDetail;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestorePlan;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestoreResult;
import net.kick.bis.domain.recycle.service.IRecycleBinService;
import net.kick.bis.types.enums.RecycleConflictStrategyEnum;
import net.kick.bis.types.enums.RecycleKindEnum;
import net.kick.bis.types.enums.RecycleSortEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 回收站本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "回收站", summary = "查看、移入、恢复与彻底清理回收站项目")
@Service
@RequiredArgsConstructor
public class RecycleBinMcpService {

    private final IRecycleBinService recycleBinService;
    private final IConfigStore configStore;

    /**
     * 列出回收站条目。
     */
    @Tool(name = "listRecycleItems",
            description = "列出回收站中的条目（两阶段删除的暂存区，可恢复）：返回条目 ID、类型（mod Mod 文件 / snapshot 快照 / backup 备份）、"
                    + "名称、原始文件名与路径、占用字节数、删除时间、是否损坏等，最多返回前 100 条（truncated 标记）。"
                    + "可按 type（mod / snapshot / backup，不传全部）过滤，按 filename / title / createdAt / updatedAt 排序；"
                    + "不传 sort 时按删除时间倒序（最新在前）。只读；恢复或彻底删除前先用本工具拿到条目 id。")
    public McpRecycleListResult listRecycleItems(
            @ToolParam(required = false, description = "类型过滤：mod（Mod 文件）/ snapshot（快照）/ backup（备份）；不传返回全部")
            String kind,
            @ToolParam(required = false, description = "排序字段：filename / title / createdAt / updatedAt；不传按删除时间倒序")
            String sort,
            @ToolParam(required = false, description = "排序方向：true 正序，false 倒序；省略为 true（仅传了 sort 时生效）")
            Boolean ascending) {
        RecycleKindEnum kindEnum = null;
        if (kind != null && !kind.isBlank()) {
            kindEnum = RecycleKindEnum.fromValue(kind.trim());
            if (kindEnum == null) {
                throw new IllegalArgumentException("未知的回收站类型：" + kind + "；可选值：mod / snapshot / backup");
            }
        }
        List<RecycleItemSummary> items;
        if (sort == null || sort.isBlank()) {
            items = recycleBinService.list(kindEnum);
        } else {
            items = recycleBinService.list(kindEnum, RecycleSortEnum.fromValue(sort.trim()),
                    ascending == null || ascending);
        }
        log.info("[Tool] listRecycleItems kind={}, sort={}, count={}", kind, sort,
                items == null ? 0 : items.size());
        return RecycleMcpConverter.toListResult(items);
    }

    /**
     * 查看单个回收站条目详情。
     */
    @Tool(name = "getRecycleItemDetail",
            description = "查看回收站单个条目的详情：基础信息（同列表项）以及清单内的专属数据——Mod 的标签/隐藏状态/addonlist 原位置、"
                    + "快照的名称/类型/创建时间/条目数、条目内文件列表（最多 50 个）。只读；id 取自 listRecycleItems。")
    public McpRecycleItemDetail getRecycleItemDetail(
            @ToolParam(description = "回收站条目 ID，取自 listRecycleItems 返回的 items[].id")
            String id) {
        requireNotBlank(id, "id");
        RecycleItemDetail detail = recycleBinService.detail(id.trim());
        log.info("[Tool] getRecycleItemDetail id={}, kind={}", id,
                detail == null || detail.getKind() == null ? null : detail.getKind().getValue());
        return RecycleMcpConverter.toDetail(detail);
    }

    /**
     * 把 Mod 移入回收站。
     */
    @Tool(name = "trashModToRecycleBin",
            description = "把指定 Mod 移入回收站（两阶段删除的第一步，可恢复）：移动 VPK 与同名伴随文件到回收站，记录标签、隐藏状态与 "
                    + "addonlist 位置，并清理在线索引；工坊 Mod 也可以移入。只改变 Mod 所在位置，不会立即释放磁盘。"
                    + "写操作：仅在用户明确要求删除某个 Mod 时调用；它不是永久删除，彻底删除请对条目 id 调用 purgeRecycleItems。")
    public String trashModToRecycleBin(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk，仅文件名不带路径），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(required = false, description = "可选：VPK 文件绝对路径；根目录与 workshop 可能有同名文件，知道路径时传入可精确定位，不传按文件名查找")
            String filePath) {
        requireNotBlank(fileName, "fileName");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        String safePath = filePath == null || filePath.isBlank() ? null : filePath.trim();
        try {
            recycleBinService.trashMod(addonDir.toString(), fileName.trim(), safePath);
            log.info("[Tool] trashModToRecycleBin fileName={}, filePath={}", fileName, safePath);
            return "已将 Mod 移入回收站：" + fileName.trim() + "。可调用 listRecycleItems 查看条目 ID，或调用 restore 相关工具恢复。";
        } catch (IOException e) {
            throw wrap("将 Mod 移入回收站", e);
        }
    }

    /**
     * 把快照移入回收站。
     */
    @Tool(name = "trashSnapshotToRecycleBin",
            description = "把指定快照整体移入回收站（两阶段删除的第一步，可恢复）：移动快照目录并删除快照索引。"
                    + "写操作：仅在用户明确要求删除某个快照时调用，snapshotId 由用户提供或被删列表中的 ID。")
    public String trashSnapshotToRecycleBin(
            @ToolParam(description = "要删除的快照 ID")
            String snapshotId) {
        requireNotBlank(snapshotId, "snapshotId");
        try {
            recycleBinService.trashSnapshot(snapshotId.trim());
            log.info("[Tool] trashSnapshotToRecycleBin snapshotId={}", snapshotId);
            return "已将快照移入回收站：" + snapshotId.trim() + "。可调用 listRecycleItems 查看条目 ID，或调用 restore 相关工具恢复。";
        } catch (IOException e) {
            throw wrap("将快照移入回收站", e);
        }
    }

    /**
     * 生成恢复计划（只读预检）。
     */
    @Tool(name = "planRecycleRestore",
            description = "生成回收站恢复计划（只读比对，不修改磁盘）：逐条检查要恢复的条目 ID，返回恢复目标路径、是否冲突、是否可恢复、"
                    + "阻断原因，以及可恢复/冲突/不可恢复数量汇总。targetRoot 不传表示还原到原位置；传入自定义恢复目录绝对路径则恢复到该目录。"
                    + "恢复前建议先调用本工具；若存在冲突，先向用户说明并确认策略（skip / overwrite / rename）后再调用 restoreRecycleItems。")
    public McpRecycleRestorePlan planRecycleRestore(
            @ToolParam(description = "要恢复的回收站条目 ID 列表，取自 listRecycleItems 返回的 items[].id")
            List<String> ids,
            @ToolParam(required = false, description = "自定义恢复目录绝对路径；不传表示还原到原始位置")
            String targetRoot) {
        List<String> safeIds = normalizeIds(ids);
        String root = targetRoot == null || targetRoot.isBlank() ? null : targetRoot.trim();
        try {
            RecycleRestorePlan plan = recycleBinService.plan(safeIds, root);
            log.info("[Tool] planRecycleRestore count={}, targetRoot={}, conflict={}", safeIds.size(), root,
                    plan == null ? null : plan.isHasConflict());
            return RecycleMcpConverter.toPlan(plan);
        } catch (IOException e) {
            throw wrap("生成恢复计划", e);
        }
    }

    /**
     * 执行恢复。
     */
    @Tool(name = "restoreRecycleItems",
            description = "把回收站条目恢复到原位置或 targetRoot 指定目录：按 strategy 处理同名冲突——skip（跳过冲突项，默认）、"
                    + "overwrite（覆盖目标位置同名文件，危险）、rename（改名后恢复，如 原名 (1).vpk）；逐条独立执行，已成功的条目不会回滚。"
                    + "写操作：仅在用户明确要求恢复条目时调用；存在冲突或使用 overwrite 前必须先向用户说明并确认。建议先调用 planRecycleRestore 查看冲突。")
    public McpRecycleRestoreResult restoreRecycleItems(
            @ToolParam(description = "要恢复的回收站条目 ID 列表，取自 listRecycleItems 返回的 items[].id")
            List<String> ids,
            @ToolParam(required = false, description = "自定义恢复目录绝对路径；不传表示还原到原始位置")
            String targetRoot,
            @ToolParam(required = false, description = "冲突处理策略：skip（跳过冲突，默认）/ overwrite（覆盖同名文件）/ rename（改名后恢复）；不传默认 skip")
            String strategy) {
        List<String> safeIds = normalizeIds(ids);
        String root = targetRoot == null || targetRoot.isBlank() ? null : targetRoot.trim();
        RecycleConflictStrategyEnum strategyEnum = parseStrategy(strategy);
        try {
            RecycleRestoreResult result = recycleBinService.restore(safeIds, root, strategyEnum);
            log.info("[Tool] restoreRecycleItems count={}, strategy={}, restored={}, skipped={}, failed={}",
                    safeIds.size(), strategyEnum.getValue(),
                    result == null ? null : result.getRestored(),
                    result == null ? null : result.getSkipped(),
                    result == null ? null : result.getFailed());
            return RecycleMcpConverter.toRestoreResult(result);
        } catch (IOException e) {
            throw wrap("恢复回收站条目", e);
        }
    }

    /**
     * 彻底删除指定条目。
     */
    @Tool(name = "purgeRecycleItems",
            description = "彻底删除回收站中的指定条目：删除条目目录与索引，立即释放磁盘且【不可恢复】。"
                    + "高风险破坏性操作：仅在用户明确要求永久删除，且明确确认了条目 ID 与不可恢复后果时调用（先 listRecycleItems / detail 向用户确认条目）。")
    public int purgeRecycleItems(
            @ToolParam(description = "要永久删除的回收站条目 ID 列表，取自 listRecycleItems 返回的 items[].id")
            List<String> ids) {
        List<String> safeIds = normalizeIds(ids);
        try {
            int removed = recycleBinService.purge(safeIds);
            log.info("[Tool] purgeRecycleItems count={}, removed={}", safeIds.size(), removed);
            return removed;
        } catch (IOException e) {
            throw wrap("彻底删除回收站条目", e);
        }
    }

    /**
     * 清空回收站。
     */
    @Tool(name = "purgeAllRecycleItems",
            description = "清空回收站：永久删除全部条目目录与索引，立即释放磁盘且【不可恢复】。"
                    + "高风险破坏性操作：仅在用户明确要求清空整个回收站，并被告知不可恢复且确认后调用；只想删部分条目请用 purgeRecycleItems。")
    public int purgeAllRecycleItems() {
        try {
            int removed = recycleBinService.purgeAll();
            log.info("[Tool] purgeAllRecycleItems removed={}", removed);
            return removed;
        } catch (IOException e) {
            throw wrap("清空回收站", e);
        }
    }

    private static RecycleConflictStrategyEnum parseStrategy(String strategy) {
        if (strategy == null || strategy.isBlank()) {
            return RecycleConflictStrategyEnum.SKIP;
        }
        String value = strategy.trim().toLowerCase(Locale.ROOT);
        if (!"skip".equals(value) && !"overwrite".equals(value) && !"rename".equals(value)) {
            throw new IllegalArgumentException("未知的冲突策略：" + strategy + "；可选值：skip / overwrite / rename");
        }
        return RecycleConflictStrategyEnum.fromValue(value);
    }

    private static List<String> normalizeIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("ids 不能为空，请传入至少一个回收站条目 ID");
        }
        List<String> result = new ArrayList<>();
        for (String id : ids) {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("ids 中不能包含空 ID");
            }
            result.add(id.trim());
        }
        return result;
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }

    private static IllegalStateException wrap(String action, IOException e) {
        String message = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
        return new IllegalStateException(action + "失败：" + message, e);
    }
}