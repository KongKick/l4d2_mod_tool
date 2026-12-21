package net.kick.bis.domain.agent.service.armory.mcp.server.modExportMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IModExportService（选中 Mod 打包导出为 ZIP）包装成 AI 可调用的 @Tool 方法。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 modExportMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.modExportMcpService.valobj.McpModExportResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.model.valobj.ModExportResult;
import net.kick.bis.domain.mod.service.IModExportService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Mod 导出本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "Mod 导出", summary = "将 Mod 打包导出为 ZIP 文件")
@Service
@RequiredArgsConstructor
public class ModExportMcpService {

    private final IModExportService modExportService;
    private final IConfigStore configStore;

    /**
     * 把选中的 Mod 打包导出为 ZIP。
     */
    @Tool(name = "exportModsToZip",
            description = "把选中的 Mod（VPK 文件，可在启用/禁用/工坊任意位置定位）打包导出为一个 ZIP 文件到本机路径，"
                    + "返回输出路径、请求文件数与实际导出数。可选附带同名预览图与 .meta 文件（includeExtra），可选在 ZIP 内按 Mod 标题重命名条目"
                    + "（renameToTitle）。只读源 VPK，不修改或删除源文件；若目标 ZIP 已存在会被覆盖。"
                    + "写操作：仅在用户明确要求导出/备份 Mod，并给出了本机目标 ZIP 绝对路径（且其父目录已存在）时调用。")
    public McpModExportResult exportModsToZip(
            @ToolParam(description = "要导出的 Mod 文件名列表（每个都含 .vpk），取自 listMods 返回的 fileName")
            List<String> fileNames,
            @ToolParam(description = "目标 ZIP 文件的绝对路径（父目录必须已存在），由用户提供，例如 D:\\backup\\mods.zip")
            String outputPath,
            @ToolParam(required = false, description = "是否附带同名预览图与 .meta 文件：true 附带，false 或省略不附带")
            Boolean includeExtra,
            @ToolParam(required = false, description = "是否在 ZIP 内按 Mod 标题重命名条目：true 重命名，false 或省略保持原文件名")
            Boolean renameToTitle) {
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
        if (outputPath == null || outputPath.isBlank()) {
            throw new IllegalArgumentException("outputPath 不能为空，请提供目标 ZIP 的绝对路径");
        }
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ModExportResult result = modExportService.exportZip(addonDir.toString(), names, outputPath.trim(),
                    Boolean.TRUE.equals(includeExtra), Boolean.TRUE.equals(renameToTitle));
            log.info("[Tool] exportModsToZip count={}, outputPath={}, exported={}", names.size(), outputPath,
                    result == null ? null : result.getExportedFiles());
            if (result == null) {
                return McpModExportResult.builder().outputPath(outputPath.trim()).totalFiles(names.size()).build();
            }
            return McpModExportResult.builder()
                    .outputPath(result.getOutputPath())
                    .totalFiles(result.getTotalFiles())
                    .exportedFiles(result.getExportedFiles())
                    .build();
        } catch (IOException e) {
            throw new IllegalStateException("导出 Mod ZIP 失败：" + message(e), e);
        }
    }

    private static String message(IOException e) {
        return e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
    }
}