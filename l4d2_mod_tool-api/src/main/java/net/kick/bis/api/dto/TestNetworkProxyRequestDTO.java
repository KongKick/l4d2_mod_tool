package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载代理连通性测试的候选主机与端口。
 * 使用方：NetworkProxyController#test。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * 测试网络代理请求。
 */
@Data
public class TestNetworkProxyRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待测试的代理主机 */
    private String host;

    /** 待测试的代理端口 */
    private Integer port;
}
