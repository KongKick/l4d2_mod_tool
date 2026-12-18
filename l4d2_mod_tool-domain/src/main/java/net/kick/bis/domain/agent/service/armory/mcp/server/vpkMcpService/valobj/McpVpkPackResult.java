package net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：VPK 打包结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * VPK 打包结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpVpkPackResult {

    /** 打包源目录绝对路径 */
    private String sourceDir;
    /** 生成的 .vpk 文件绝对路径（固定 VPK v1 格式；同名时自动追加 (1) 序号，不覆盖已有文件） */
    private String outputPath;
    /** 源目录递归收集到的文件总数 */
    private int totalFiles;
    /** 实际写入 VPK 的文件数 */
    private int packedFiles;
}