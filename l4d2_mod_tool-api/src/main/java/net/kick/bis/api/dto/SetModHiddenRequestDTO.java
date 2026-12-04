package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“隐藏/取消隐藏 Mod”接口的请求体，对应 POST /api/v1/mods/hidden。
 * 使用方：trigger 层 ModController#setHidden，校验后写入 domain.tagIndexStore 的 mod_tag 表。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 隐藏/取消隐藏 Mod 请求：只写本地索引，不改文件名，不影响游戏加载。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SetModHiddenRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标 .vpk 文件名 */
    private String fileName;

    /** true 隐藏 / false 取消隐藏 */
    private Boolean hidden;
}
