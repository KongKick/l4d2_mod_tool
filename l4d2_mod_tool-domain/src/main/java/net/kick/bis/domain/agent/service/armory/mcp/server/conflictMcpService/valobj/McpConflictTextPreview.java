package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— readConflictText 工具返回值。
 * 说明：原文超过 8000 字符时只返回前 8000 字符并标记 contentTruncated，防止单次工具结果撑爆模型上下文。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 冲突文件文本预览（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpConflictTextPreview {

    /** VPK 文件名 */
    private String vpkName;

    /** VPK 绝对路径 */
    private String vpkPath;

    /** VPK 内实际条目路径（保留原始大小写） */
    private String filePath;

    /** 实际使用的编码展示名，如 UTF-8 / GB18030 / UTF-16 LE */
    private String encoding;

    /** 保存回写使用的编码标识：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030 */
    private String encodingId;

    /** 原始换行方式：crlf / lf */
    private String newline;

    /** 原始字节数 */
    private long sizeBytes;

    /** 按 LF 统计的行数 */
    private int lineCount;

    /** 原始文本字符数（截断前） */
    private int contentLength;

    /** content 是否被截断 */
    private boolean contentTruncated;

    /** 解码后的文本内容（换行统一为 LF） */
    private String content;
}