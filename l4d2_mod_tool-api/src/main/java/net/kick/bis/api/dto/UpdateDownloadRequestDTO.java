package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载「下载安装包」时用户选择的下载源。
 * 使用方：trigger 层 UpdateController#download。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * 安装包下载请求。
 *
 * <p>{@code mirror} 为空或 null 时走 GitHub 直连；非空时作为前缀拼到 Release 安装包直链前。
 */
@Data
public class UpdateDownloadRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 下载源前缀，如 https://ghfast.top/；空字符串表示 GitHub 直连 */
    private String mirror;
}
