package net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：ServerRegistry 领域对象转为 MCP 视图：收藏最多 200 条、失败消息最多 100 条、时间戳格式化为本地 yyyy-MM-dd HH:mm。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpRecentServer;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpSavedServer;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpServerImportResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpServerRegistry;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpServerStatus;
import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.model.valobj.ServerImportResult;
import net.kick.bis.domain.server.model.valobj.ServerStatus;
import net.kick.bis.domain.server.model.valobj.ServerStorage;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 服务器领域对象 → MCP 返回对象。
 */
public final class ServerMcpConverter {

    private static final int MAX_SERVERS = 200;
    private static final int MAX_MESSAGES = 100;
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private ServerMcpConverter() {
    }

    public static McpServerRegistry toRegistry(ServerStorage source) {
        if (source == null) {
            return McpServerRegistry.builder().build();
        }
        List<SavedServer> allServers = source.getServers() == null
                ? List.of() : source.getServers().stream().filter(Objects::nonNull).toList();
        List<McpSavedServer> servers = new ArrayList<>();
        for (SavedServer server : allServers) {
            if (servers.size() >= MAX_SERVERS) {
                break;
            }
            servers.add(toSavedServer(server));
        }
        List<McpRecentServer> recent = new ArrayList<>();
        if (source.getRecent() != null) {
            source.getRecent().stream().filter(Objects::nonNull).forEach(item -> recent.add(toRecentServer(item)));
        }
        return McpServerRegistry.builder()
                .serverCount(allServers.size())
                .serversTruncated(allServers.size() > servers.size())
                .servers(servers)
                .recent(recent)
                .build();
    }

    public static McpSavedServer toSavedServer(SavedServer source) {
        if (source == null) {
            return null;
        }
        return McpSavedServer.builder()
                .id(source.getId())
                .name(source.getName())
                .address(source.getAddress())
                .weight(source.getWeight())
                .createdAt(source.getCreatedAt())
                .updatedAt(source.getUpdatedAt())
                .build();
    }

    public static McpRecentServer toRecentServer(RecentServer source) {
        if (source == null) {
            return null;
        }
        return McpRecentServer.builder()
                .name(source.getName())
                .address(source.getAddress())
                .lastConnectedAt(source.getLastConnectedAt() == null
                        ? null : TIME_FMT.format(Instant.ofEpochMilli(source.getLastConnectedAt())))
                .build();
    }

    public static McpServerStatus toStatus(ServerStatus source) {
        if (source == null) {
            return null;
        }
        return McpServerStatus.builder()
                .address(source.getAddress())
                .online(source.isOnline())
                .name(source.getName())
                .map(source.getMap())
                .players(source.getPlayers())
                .maxPlayers(source.getMaxPlayers())
                .pingMs(source.getPingMs())
                .error(source.getError())
                .build();
    }

    public static McpServerImportResult toImportResult(ServerImportResult source) {
        if (source == null) {
            return McpServerImportResult.builder().build();
        }
        List<String> all = source.getMessages() == null ? List.of() : source.getMessages();
        List<String> messages = new ArrayList<>();
        for (String message : all) {
            if (messages.size() >= MAX_MESSAGES) {
                break;
            }
            if (message != null) {
                messages.add(message);
            }
        }
        return McpServerImportResult.builder()
                .imported(source.getImported())
                .updated(source.getUpdated())
                .skipped(source.getSkipped())
                .failed(source.getFailed())
                .messages(messages)
                .messagesTruncated(all.size() > messages.size())
                .build();
    }
}