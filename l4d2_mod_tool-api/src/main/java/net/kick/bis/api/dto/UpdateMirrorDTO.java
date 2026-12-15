package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载「读取安装包下载源」接口的响应数据。
 * 使用方：trigger 层 UpdateController#getMirrors / #probeMirrors。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 一个安装包下载源及其测速结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateMirrorDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 下载源展示名，如「GitCode 国内」「GitHub 直连」「ghfast 镜像」 */
    private String label;

    /** direct=true 时是完整安装包地址；false 时是镜像前缀 */
    private String url;

    /** true 表示 url 是完整安装包地址；false 表示 url 是镜像前缀 */
    private boolean direct;

    /** 延迟毫秒数；0 表示尚未测速，-1 表示超时或不可用 */
    private long latencyMs;
}
