package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：PUT /api/v1/mods/vpk/edit-session/{sessionId}/text 的请求体。
 */

import lombok.Data;

import java.io.Serializable;

/** 保存 VPK 文本到工作区请求 */
@Data
public class VpkTextSaveRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 编辑器内容 */
    private String content;
    /** 原编码，来自读取接口 */
    private String encoding;
    /** 原换行，来自读取接口 */
    private String newline;
}