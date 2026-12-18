package net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：代理连通性测试结果的 MCP 视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 代理连通性测试结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpNetworkProxyTestResult {

    /** 代理是否可用 */
    private boolean ok;

    /** 请求耗时，毫秒；失败时为 null */
    private Long latencyMs;

    /** 面向用户的结果说明 */
    private String message;
}