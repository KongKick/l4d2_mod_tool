package net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：全局 HTTP 代理设置的 MCP 视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 全局 HTTP 代理设置。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpNetworkProxySettings {

    /** 是否启用全局 HTTP 代理 */
    private boolean enabled;

    /** 代理主机（IPv4、IPv6 或域名） */
    private String host;

    /** 代理端口 */
    private int port;
}