package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：POST /api/v1/mods/vpk/edit-session 的请求体。
 */

import lombok.Data;

import java.io.Serializable;

/** 创建 VPK 编辑会话请求 */
@Data
public class VpkEditSessionRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Mod 文件名，如 xxx.vpk；只允许 base name */
    private String fileName;
}