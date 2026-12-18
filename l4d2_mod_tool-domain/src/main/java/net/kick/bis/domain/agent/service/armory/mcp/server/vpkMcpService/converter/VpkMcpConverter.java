package net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：VPK 打包/解包领域结果转为 MCP 返回对象。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService.valobj.McpVpkPackResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService.valobj.McpVpkUnpackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkUnpackResult;

/**
 * VPK 领域对象 → MCP 返回对象。
 */
public final class VpkMcpConverter {

    private VpkMcpConverter() {
    }

    public static McpVpkUnpackResult toUnpackResult(VpkUnpackResult source) {
        if (source == null) {
            return null;
        }
        return McpVpkUnpackResult.builder()
                .sourcePath(source.getSourcePath())
                .outputDir(source.getOutputDir())
                .totalFiles(source.getTotalFiles())
                .extractedFiles(source.getExtractedFiles())
                .skippedFiles(source.getSkippedFiles())
                .build();
    }

    public static McpVpkPackResult toPackResult(VpkPackResult source) {
        if (source == null) {
            return null;
        }
        return McpVpkPackResult.builder()
                .sourceDir(source.getSourceDir())
                .outputPath(source.getOutputPath())
                .totalFiles(source.getTotalFiles())
                .packedFiles(source.getPackedFiles())
                .build();
    }
}