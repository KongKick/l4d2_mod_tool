package net.kick.bis.domain.agent.service.armory.mcp.server.modExportMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：导出 ZIP 结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Mod 导出结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModExportResult {

    /** 生成的 ZIP 绝对路径 */
    private String outputPath;

    /** 请求导出的文件数 */
    private int totalFiles;

    /** 实际写入成功的 VPK 数 */
    private int exportedFiles;
}