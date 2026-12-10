package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载代理连通性测试结果。
 * 使用方：NetworkProxyController#test。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 网络代理测试结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkProxyTestResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 代理是否可用 */
    private Boolean ok;

    /** 请求耗时，毫秒；失败时为 null */
    private Long latencyMs;

    /** 面向用户的结果说明 */
    private String message;
}
