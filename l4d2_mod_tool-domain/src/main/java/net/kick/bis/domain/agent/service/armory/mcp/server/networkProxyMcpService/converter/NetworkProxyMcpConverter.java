package net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：NetworkProxySettings / NetworkProxyTestResult 转为 MCP 视图。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService.valobj.McpNetworkProxySettings;
import net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService.valobj.McpNetworkProxyTestResult;
import net.kick.bis.domain.network.model.valobj.NetworkProxySettings;
import net.kick.bis.domain.network.model.valobj.NetworkProxyTestResult;

/**
 * 网络代理领域对象 → MCP 返回对象。
 */
public final class NetworkProxyMcpConverter {

    private NetworkProxyMcpConverter() {
    }

    public static McpNetworkProxySettings toSettings(NetworkProxySettings source) {
        if (source == null) {
            return McpNetworkProxySettings.builder().build();
        }
        return McpNetworkProxySettings.builder()
                .enabled(source.isEnabled())
                .host(source.getHost())
                .port(source.getPort())
                .build();
    }

    public static McpNetworkProxyTestResult toTestResult(NetworkProxyTestResult source) {
        if (source == null) {
            return McpNetworkProxyTestResult.builder().build();
        }
        return McpNetworkProxyTestResult.builder()
                .ok(source.isOk())
                .latencyMs(source.getLatencyMs())
                .message(source.getMessage())
                .build();
    }
}