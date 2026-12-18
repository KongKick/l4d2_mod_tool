package net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：喷漆导出结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 喷漆导出结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpSprayExportResult {

    /** 导出目录绝对路径 */
    private String outputDir;
    /** 最终输出基名（不含扩展名）；重名时会追加 (1) 等序号，可能与请求的 name 不同 */
    private String fileName;
    /** 生成的 .vtf 绝对路径 */
    private String vtfPath;
    /** 生成的 .vmt 绝对路径 */
    private String vmtPath;
}