package net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：VPK 文本条目预览的精简视图：超过 8000 字符截断并标记，保留编码与换行方式。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * VPK 文本条目预览。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpVpkTextFile {

    /** 条目完整路径 */
    private String path;

    /** 原始编码标识：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030 */
    private String encoding;

    /** 原始换行方式：crlf / lf */
    private String newline;

    /** 条目完整长度，单位字节 */
    private long sizeBytes;

    /** 读取时是否因为字节上限只返回了开头一段 */
    private boolean sourceTruncated;

    /** 原始文本字符数（截断前） */
    private int contentLength;

    /** 文本内容（最多 8000 字符） */
    private String content;

    /** 是否因为超过 8000 字符被截断；截断时不要直接整段写回 */
    private boolean contentTruncated;
}