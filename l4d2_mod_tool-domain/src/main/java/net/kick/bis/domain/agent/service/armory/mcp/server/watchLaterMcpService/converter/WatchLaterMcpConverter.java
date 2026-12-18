package net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：把领域对象 WatchLaterItem / 条目列表转换为 MCP 返回 DTO，并限制返回条数。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService.valobj.McpWatchLaterItem;
import net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService.valobj.McpWatchLaterList;
import net.kick.bis.domain.watchLater.model.valobj.WatchLaterItem;

import java.util.ArrayList;
import java.util.List;

/**
 * 稍后再看 MCP 转换器。
 */
public final class WatchLaterMcpConverter {

    /** 列表最多返回的条目数，超出部分截断并标记 truncated */
    private static final int MAX_ITEMS = 200;

    private WatchLaterMcpConverter() {
    }

    /**
     * 领域条目 → MCP 条目。
     */
    public static McpWatchLaterItem toItem(WatchLaterItem source) {
        if (source == null) {
            return null;
        }
        return McpWatchLaterItem.builder()
                .publishedFileId(source.getPublishedFileId())
                .title(source.getTitle())
                .previewUrl(source.getPreviewUrl())
                .creator(source.getCreator())
                .fileType(source.getFileType())
                .views(source.getViews())
                .subscriptions(source.getSubscriptions())
                .favorited(source.getFavorited())
                .addedAt(source.getAddedAt())
                .build();
    }

    /**
     * 领域列表 → MCP 列表（限制条数）。
     */
    public static McpWatchLaterList toList(List<WatchLaterItem> sources) {
        List<WatchLaterItem> safe = sources == null ? List.of() : sources;
        List<McpWatchLaterItem> items = new ArrayList<>();
        for (WatchLaterItem source : safe) {
            if (source == null) {
                continue;
            }
            if (items.size() >= MAX_ITEMS) {
                break;
            }
            items.add(toItem(source));
        }
        return McpWatchLaterList.builder()
                .total(safe.size())
                .returned(items.size())
                .truncated(safe.size() > items.size())
                .items(items)
                .build();
    }
}