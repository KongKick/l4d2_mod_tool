package net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：VPK 解包结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * VPK 解包结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpVpkUnpackResult {

    /** 源 .vpk 绝对路径（回显请求参数） */
    private String sourcePath;
    /** 实际解压目录绝对路径（targetRoot 下新建的同名文件夹，重名时追加 (1)、(2)…） */
    private String outputDir;
    /** 索引中的条目总数 */
    private int totalFiles;
    /** 成功写出的条目数 */
    private int extractedFiles;
    /** 跳过的外部归档条目数（xxx_001.vpk 无法从单文件解出） */
    private int skippedFiles;
}