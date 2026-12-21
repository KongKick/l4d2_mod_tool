package net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 文件职责：Mod 查询与管理类 AI 工具（@Tool 方法，走 local 通道进程内调用）：
 *          列表查询、单个/批量启停、工坊转本地、重命名、移动到指定目录。
 * 数据来源：IConfigStore 读取用户已配置的 addons 目录 → IModManageService 操作 → ModMcpConverter 转精简视图。
 * 说明：addons 路径不让模型填写，由程序从配置读取，避免模型编造本机路径、新手用户也不会知道路径。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 modMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.converter.ModMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj.McpBatchOpResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj.McpModEntity;
import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj.McpModMoveResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.BatchOpResult;
import net.kick.bis.domain.mod.model.valobj.ModMoveResult;
import net.kick.bis.domain.mod.service.IModManageService;
import net.kick.bis.types.enums.ModSortEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Mod 查询与管理本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "Mod 管理", summary = "查询、启停、重命名、移动和转移 Mod")
@Service
@RequiredArgsConstructor
public class ModMcpService {

    private final IModManageService modManageService;
    private final IConfigStore configStore;

    /**
     * 查询本机已安装的全部 Mod。
     *
     * @param sort      排序字段：filename / title / updated / loadOrder；缺省 filename
     * @param ascending 是否正序；缺省 true
     * @return 精简后的 Mod 列表；没有 Mod 时返回空列表
     */
    @Tool(name = "listMods",
            description = "查询玩家本机已安装的全部求生之路2 Mod 列表（含启用、禁用和创意工坊），"
                    + "返回每个 Mod 的文件名、标题、位置、大小、标签、作者、版本、工坊 ID、解析错误等摘要。"
                    + "可按 filename（文件名）/ title（Mod 名）/ updated（更新时间）/ loadOrder（addonlist 加载顺序）排序，默认按文件名正序。"
                    + "用户问『我装了哪些 Mod』『某个 Mod 叫什么文件名』『加载顺序是什么』时调用。"
                    + "如果返回未设置游戏目录或目录不存在的错误，先向用户询问 Left 4 Dead 2 游戏根目录，"
                    + "调用 saveGameDir 保存（可用 getConfig 确认当前配置）后重新调用本工具。")
    public List<McpModEntity> listMods(
            @ToolParam(required = false, description = "排序字段：filename（文件名）/ title（Mod 名）/ updated（更新时间）/ loadOrder（加载顺序）；不传默认 filename")
            String sort,
            @ToolParam(required = false, description = "是否正序：true 或省略为正序，false 为倒序")
            Boolean ascending) {
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        ModSortEnum sortField = sort == null || sort.isBlank() ? ModSortEnum.FILE_NAME : ModSortEnum.fromValue(sort.trim());
        List<ModEntity> modEntities = modManageService.listMods(addonDir.toString(), sortField,
                ascending == null || ascending);
        if (modEntities == null || modEntities.isEmpty()) {
            return List.of();
        }
        return modEntities.stream()
                .filter(Objects::nonNull)
                .map(ModMcpConverter::toMcpModEntity)
                .toList();
    }

    /**
     * 切换单个 Mod 的启用状态。
     */
    @Tool(name = "toggleMod",
            description = "切换单个 Mod 的启用/禁用状态：在 addons 根目录与 disabled 目录之间移动文件（及同名伴随文件）。"
                    + "创意工坊 Mod 不能直接启停，需要先用 transferWorkshopMod 转为本地 Mod。"
                    + "写操作：仅在用户明确要求启用或禁用某个 Mod 时调用，fileName 取自 listMods 返回的 fileName。")
    public McpModEntity toggleMod(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName) {
        requireNotBlank(fileName, "fileName");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ModEntity mod = modManageService.toggle(addonDir.toString(), fileName.trim());
            log.info("[Tool] toggleMod fileName={}, location={}", fileName,
                    mod == null || mod.getLocation() == null ? null : mod.getLocation());
            return ModMcpConverter.toMcpModEntity(mod);
        } catch (IOException e) {
            throw new IllegalStateException("切换 Mod 启用状态失败：" + message(e), e);
        }
    }

    /**
     * 批量启用/禁用 Mod。
     */
    @Tool(name = "batchToggleMods",
            description = "批量启用或禁用多个 Mod：逐个切换，单个失败不影响其余，逐项返回成功/失败与原因；工坊 Mod 会逐项失败并提示原因。"
                    + "写操作：仅在用户明确要求批量启用或禁用 Mod 时调用，fileNames 取自 listMods 返回的 fileName。")
    public List<McpBatchOpResult> batchToggleMods(
            @ToolParam(description = "true 启用（移到根目录），false 禁用（移到 disabled 目录）")
            Boolean enable,
            @ToolParam(description = "要启用的 Mod 文件名列表（每个都含 .vpk），取自 listMods 返回的 fileName")
            List<String> fileNames) {
        if (enable == null) {
            throw new IllegalArgumentException("enable 不能为空：true 启用，false 禁用");
        }
        List<String> names = normalizeNames(fileNames);
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        List<BatchOpResult> results = modManageService.batchToggle(addonDir.toString(), enable, names);
        log.info("[Tool] batchToggleMods enable={}, count={}", enable, names.size());
        List<McpBatchOpResult> views = new ArrayList<>();
        if (results != null) {
            for (BatchOpResult result : results) {
                if (result == null) {
                    continue;
                }
                views.add(McpBatchOpResult.builder()
                        .fileName(result.getFileName())
                        .status(result.getStatus() == null ? null : result.getStatus().getValue())
                        .statusDesc(result.getStatus() == null ? null : result.getStatus().getDesc())
                        .message(result.getMessage())
                        .build());
            }
        }
        return views;
    }

    /**
     * 把创意工坊 Mod 转移为本地 Mod。
     */
    @Tool(name = "transferWorkshopMod",
            description = "把 addons/workshop 下的创意工坊 Mod（及其同名预览图/.meta 伴随文件）转移到 addons 根目录，使其成为可启停的本地 Mod，"
                    + "转移后位于根目录即处于启用状态。仅允许对工坊位置的文件调用；根目录已有同名文件或文件不在 workshop 时会报错。"
                    + "写操作：仅在用户明确要求把工坊 Mod 转为本地/可禁用时调用。")
    public McpModEntity transferWorkshopMod(
            @ToolParam(description = "创意工坊 Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的位置为创意工坊的 fileName")
            String fileName) {
        requireNotBlank(fileName, "fileName");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ModEntity mod = modManageService.transferFromWorkshop(addonDir.toString(), fileName.trim());
            log.info("[Tool] transferWorkshopMod fileName={}", fileName);
            return ModMcpConverter.toMcpModEntity(mod);
        } catch (IOException e) {
            throw new IllegalStateException("转移工坊 Mod 失败：" + message(e), e);
        }
    }

    /**
     * 重命名 Mod 文件。
     */
    @Tool(name = "renameMod",
            description = "重命名 Mod 的 VPK 文件：保持所在目录（启用/禁用）不变，同步迁移同名伴随文件、标签索引与 addonlist.txt 条目。"
                    + "创意工坊文件（文件名含工坊 ID）会破坏工坊识别，禁止重命名；新旧文件名都必须以 .vpk 结尾且不能相同。"
                    + "写操作：仅在用户明确要求重命名某个 Mod 时调用，newFileName 由用户提供或按用户要求拟定并确认。")
    public McpModEntity renameMod(
            @ToolParam(description = "原文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "新的文件名（仅文件名、不能带路径，必须以 .vpk 结尾），例如 my_mod_new.vpk")
            String newFileName) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(newFileName, "newFileName");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ModEntity mod = modManageService.rename(addonDir.toString(), fileName.trim(), newFileName.trim());
            log.info("[Tool] renameMod fileName={}, newFileName={}", fileName, newFileName);
            return ModMcpConverter.toMcpModEntity(mod);
        } catch (IOException e) {
            throw new IllegalStateException("重命名 Mod 失败：" + message(e), e);
        }
    }

    /**
     * 把选中 Mod 移动到用户指定目录。
     */
    @Tool(name = "moveModsToDirectory",
            description = "把选中的 Mod（VPK 及同名伴随文件）从 addons 移动到用户指定的目录，移动后文件不再在 addons 中、游戏不再加载，"
                    + "并同步清理标签索引、解析缓存与 addonlist 条目；目标目录不存在会自动创建，单个失败不影响其余。"
                    + "高风险写操作：仅在用户明确要求把 Mod 移出游戏目录，并给出了目标目录绝对路径时调用；移动前提醒用户文件将不再被游戏加载。")
    public McpModMoveResult moveModsToDirectory(
            @ToolParam(description = "要移动的 Mod 文件名列表（每个都含 .vpk），取自 listMods 返回的 fileName")
            List<String> fileNames,
            @ToolParam(description = "目标目录绝对路径（由用户提供），目录不存在时自动创建")
            String targetDir) {
        List<String> names = normalizeNames(fileNames);
        requireNotBlank(targetDir, "targetDir");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ModMoveResult result = modManageService.moveToDirectory(addonDir.toString(), names, targetDir.trim());
            log.info("[Tool] moveModsToDirectory count={}, targetDir={}, success={}", names.size(), targetDir,
                    result == null ? null : result.getSuccessCount());
            List<String> errors = new ArrayList<>();
            if (result != null && result.getErrors() != null) {
                result.getErrors().stream().filter(Objects::nonNull).forEach(errors::add);
            }
            return McpModMoveResult.builder()
                    .successCount(result == null ? 0 : result.getSuccessCount())
                    .failCount(result == null ? 0 : result.getFailCount())
                    .errors(errors)
                    .build();
        } catch (IOException e) {
            throw new IllegalStateException("移动 Mod 失败：" + message(e), e);
        }
    }

    private static List<String> normalizeNames(List<String> fileNames) {
        if (fileNames == null || fileNames.isEmpty()) {
            throw new IllegalArgumentException("fileNames 不能为空，请传入至少一个 Mod 文件名");
        }
        List<String> names = new ArrayList<>();
        for (String name : fileNames) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("fileNames 中不能包含空文件名");
            }
            names.add(name.trim());
        }
        return names;
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }

    private static String message(IOException e) {
        return e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
    }
}