package net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：喷漆安装（打包成 addons 下 VPK）结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 喷漆安装结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpSprayInstallResult {

    /** 安装到 addons 的 VPK 名（不含 .vpk 扩展名） */
    private String packageName;
    /** 生成的 .vpk 文件绝对路径 */
    private String outputPath;
    /** 打包的源文件总数（通常为 2：.vtf + .vmt） */
    private int totalFiles;
    /** 实际写入 VPK 的文件数 */
    private int packedFiles;
}