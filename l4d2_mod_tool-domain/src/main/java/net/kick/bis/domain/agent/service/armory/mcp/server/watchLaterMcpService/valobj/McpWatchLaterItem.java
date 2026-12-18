package net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个「稍后再看」工坊物品快照的展示视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 稍后再看条目。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWatchLaterItem {

    /** 工坊物品 ID（Steam publishedfileid，纯数字字符串） */
    private String publishedFileId;
    /** 物品标题（加入时为空则由领域服务兜底为「工坊 #ID」） */
    private String title;
    /** 缩略图 URL（http/https） */
    private String previewUrl;
    /** 作者名（Steam 昵称） */
    private String creator;
    /** 物品类型（0=社区物品，2=收藏集） */
    private int fileType;
    /** 浏览次数 */
    private long views;
    /** 订阅数 */
    private long subscriptions;
    /** 收藏数 */
    private long favorited;
    /** 加入时间（ISO-8601 字符串）；重复加入保留原值 */
    private String addedAt;
}