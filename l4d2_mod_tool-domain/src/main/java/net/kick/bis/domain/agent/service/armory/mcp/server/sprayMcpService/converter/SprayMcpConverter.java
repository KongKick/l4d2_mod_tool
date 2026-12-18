package net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：喷漆领域结果转为 MCP 返回对象。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService.valobj.McpSprayExportResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService.valobj.McpSprayInstallResult;
import net.kick.bis.domain.spray.model.valobj.SprayExportResult;
import net.kick.bis.domain.spray.model.valobj.SprayInstallResult;

/**
 * 喷漆领域对象 → MCP 返回对象。
 */
public final class SprayMcpConverter {

    private SprayMcpConverter() {
    }

    public static McpSprayExportResult toExportResult(SprayExportResult source) {
        if (source == null) {
            return null;
        }
        return McpSprayExportResult.builder()
                .outputDir(source.getOutputDir())
                .fileName(source.getFileName())
                .vtfPath(source.getVtfPath())
                .vmtPath(source.getVmtPath())
                .build();
    }

    public static McpSprayInstallResult toInstallResult(SprayInstallResult source) {
        if (source == null) {
            return null;
        }
        return McpSprayInstallResult.builder()
                .packageName(source.getPackageName())
                .outputPath(source.getOutputPath())
                .totalFiles(source.getTotalFiles())
                .packedFiles(source.getPackedFiles())
                .build();
    }
}