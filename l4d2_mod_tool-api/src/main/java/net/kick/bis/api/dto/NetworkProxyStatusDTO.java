package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载当前网络代理设置。
 * 使用方：NetworkProxyController#get 与 #save。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 网络代理状态。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkProxyStatusDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 是否开启代理 */
    private Boolean enabled;

    /** 代理主机 */
    private String host;

    /** 代理端口 */
    private Integer port;
}
