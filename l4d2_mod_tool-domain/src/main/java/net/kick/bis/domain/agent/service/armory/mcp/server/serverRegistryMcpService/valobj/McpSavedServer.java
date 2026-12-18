package net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：服务器收藏条目视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 收藏的服务器。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpSavedServer {

    /** 记录 ID */
    private String id;
    /** 显示名称 */
    private String name;
    /** 规范化后的地址 host:port */
    private String address;
    /** 排序权重，越大越靠前 */
    private Integer weight;
    /** 创建时间（ISO-8601 字符串） */
    private String createdAt;
    /** 最后更新时间（ISO-8601 字符串） */
    private String updatedAt;
}