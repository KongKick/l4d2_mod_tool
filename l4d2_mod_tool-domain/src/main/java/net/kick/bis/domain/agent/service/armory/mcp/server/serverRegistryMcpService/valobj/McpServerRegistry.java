package net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：服务器收藏与最近连接列表视图（收藏最多返回 200 条）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务器仓库视图。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpServerRegistry {

    /** 收藏总数 */
    private int serverCount;
    /** 收藏是否被截断（最多返回 200 条） */
    private boolean serversTruncated;
    /** 收藏的服务器列表 */
    @Builder.Default
    private List<McpSavedServer> servers = new ArrayList<>();
    /** 最近连接的服务器列表（最多 10 条，最新在前） */
    @Builder.Default
    private List<McpRecentServer> recent = new ArrayList<>();
}