package net.kick.bis.domain.agent.service.armory.mcp.server.modImportMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IModImportService（从本机 .vpk/.zip 导入 Mod 到 addons）包装成 AI 可调用的 @Tool 方法。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 modImportMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.modImportMcpService.valobj.McpModImportItem;
import net.kick.bis.domain.agent.service.armory.mcp.server.modImportMcpService.valobj.McpModImportSummary;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.model.valobj.ModImportResult;
import net.kick.bis.domain.mod.service.IModImportService;
import net.kick.bis.types.enums.ModImportStatusEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Mod 导入本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "Mod 导入", summary = "从本地文件导入 Mod 到 Mod 库")
@Service
@RequiredArgsConstructor
public class ModImportMcpService {

    private final IModImportService modImportService;
    private final IConfigStore configStore;

    /**
     * 从本机路径导入 .vpk/.zip 到 addons 目录。
     */
    @Tool(name = "importMods",
            description = "把本机磁盘上的 Mod 文件复制导入到游戏的 addons 目录：支持 .vpk（直接复制）和 .zip（解压提取其中所有 .vpk）；"
                    + "不支持 7z/rar。同名文件已存在时跳过不覆盖，不删除、不移动源文件，单个失败不影响其余。"
                    + "返回总数与成功/跳过/失败统计，以及逐项结果（源路径、目标文件名、状态、说明）。"
                    + "写操作：仅在用户明确要求导入 Mod，并提供了源文件绝对路径时调用；导入后可用 listMods 查看。")
    public McpModImportSummary importMods(
            @ToolParam(description = "要导入的本机源文件绝对路径列表（.vpk 或 .zip），由用户提供，例如 [\"D:\\\\Downloads\\\\mymod.vpk\"]")
            List<String> sourcePaths) {
        if (sourcePaths == null || sourcePaths.isEmpty()) {
            throw new IllegalArgumentException("sourcePaths 不能为空，请传入至少一个源文件绝对路径");
        }
        List<String> paths = new ArrayList<>();
        for (String path : sourcePaths) {
            if (path == null || path.isBlank()) {
                throw new IllegalArgumentException("sourcePaths 中不能包含空路径");
            }
            paths.add(path.trim());
        }
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        List<ModImportResult> results = modImportService.importPaths(addonDir.toString(), paths);
        List<McpModImportItem> items = new ArrayList<>();
        int imported = 0;
        int skipped = 0;
        int failed = 0;
        if (results != null) {
            for (ModImportResult result : results) {
                if (result == null) {
                    continue;
                }
                ModImportStatusEnum status = result.getStatus();
                if (status == ModImportStatusEnum.IMPORTED) {
                    imported++;
                } else if (status == ModImportStatusEnum.SKIPPED) {
                    skipped++;
                } else if (status == ModImportStatusEnum.FAILED) {
                    failed++;
                }
                items.add(McpModImportItem.builder()
                        .source(result.getSource())
                        .fileName(result.getFileName())
                        .status(status == null ? null : status.getValue())
                        .statusDesc(status == null ? null : status.getDesc())
                        .message(result.getMessage())
                        .build());
            }
        }
        log.info("[Tool] importMods total={}, imported={}, skipped={}, failed={}", paths.size(), imported, skipped, failed);
        return McpModImportSummary.builder()
                .total(paths.size())
                .imported(imported)
                .skipped(skipped)
                .failed(failed)
                .items(items)
                .build();
    }
}