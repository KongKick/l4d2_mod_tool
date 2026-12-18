package net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：最近连接服务器条目视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 最近连接过的服务器。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpRecentServer {

    /** 显示名称 */
    private String name;
    /** 规范化后的地址 host:port */
    private String address;
    /** 最近连接时间（yyyy-MM-dd HH:mm 本地时间）；无时间时为 null */
    private String lastConnectedAt;
}