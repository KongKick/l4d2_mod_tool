package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 文本条目的解码内容、原编码与换行方式。
 * 使用方：GET /api/v1/mods/vpk/text 与编辑会话读取接口。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** VPK 文本条目 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkTextFileDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目完整路径 */
    private String path;
    /** 统一 LF 的文本内容 */
    private String content;
    /** 原编码：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030 */
    private String encoding;
    /** 原换行：crlf / lf */
    private String newline;
    /** 条目完整大小 */
    private Long sizeBytes;
    /** 是否只返回了开头一段 */
    private Boolean truncated;
}