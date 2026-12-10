package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载保存全局 HTTP 代理设置的请求数据。
 * 使用方：NetworkProxyController#save。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * 保存网络代理设置请求。
 */
@Data
public class SaveNetworkProxyRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 是否开启代理 */
    private Boolean enabled;

    /** 代理主机：IPv4、IPv6 或域名 */
    private String host;

    /** 代理端口 */
    private Integer port;
}
