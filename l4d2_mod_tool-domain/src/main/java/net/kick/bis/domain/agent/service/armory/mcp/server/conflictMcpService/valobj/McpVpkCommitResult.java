package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— VPK 重建结果（文本保存 / 文件替换共用）。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * VPK 写回重建结果（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpVpkCommitResult {

    /** 重建后的 VPK 文件名 */
    private String fileName;

    /** VPK 内文件总数 */
    private int fileCount;

    /** 本次发生变化的文件数 */
    private int dirtyCount;

    /** 重建后的 VPK 字节数 */
    private long sizeBytes;

    /** 原 VPK 备份路径（.bak） */
    private String backupPath;
}