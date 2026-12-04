package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“直连服务器”接口的请求体，对应 POST /api/v1/servers/join。
 * 使用方：trigger 层 ServerController#join，地址经 ServerRegistryService#normalizeAddress 规范化后记入最近列表并调用 Steam 协议打开。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 直接连接服务器请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JoinServerRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 显示名称，可空；为空时服务端回退为规范化后的地址 */
    private String name;
    /** 服务器地址，必填；支持 host:port 或 [ipv6]:port，缺失端口时由服务端补默认端口 */
    private String address;
}
