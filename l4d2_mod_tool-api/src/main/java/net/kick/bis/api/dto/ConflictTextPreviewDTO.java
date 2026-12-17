package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：冲突文件文本预览结果，作为 POST /api/v1/conflicts/text-preview 的 data 返回。
 * 使用方：trigger 层 ConflictController#textPreview（由 ConflictDtoConverter 映射）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 单个冲突文件的文本预览
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictTextPreviewDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** VPK 文件名，如 3855123456.vpk */
    private String vpkName;
    /** VPK 绝对路径 */
    private String vpkPath;
    /** VPK 内实际条目路径（保留原始大小写） */
    private String filePath;
    /** 解码后的文本内容，换行统一为 LF */
    private String content;
    /** 实际使用的编码展示名，如 UTF-8 / GB18030 / UTF-16 LE */
    private String encoding;
    /** 保存回写使用的编码标识：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030 */
    private String encodingId;
    /** 原始换行方式：crlf / lf */
    private String newline;
    /** 原始字节数（含 preload 内联数据） */
    private long sizeBytes;
    /** 按 LF 统计的行数；空文件按 1 行展示 */
    private int lineCount;
}
