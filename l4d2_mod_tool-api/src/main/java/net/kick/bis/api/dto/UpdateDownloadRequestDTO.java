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
 * <p>{@code mirror} 为空或 null 时自动选择当前主源；
 * 非空时可以是 GitCode/GitHub 的完整直链（direct=true），也可以是 ghproxy 前缀（direct=false）。
 */
@Data
public class UpdateDownloadRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 下载源地址；空字符串表示自动选择当前主源 */
    private String mirror;
}
