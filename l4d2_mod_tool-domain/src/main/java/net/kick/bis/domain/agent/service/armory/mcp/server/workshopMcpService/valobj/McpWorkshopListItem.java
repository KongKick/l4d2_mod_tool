package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：工坊浏览列表的单个卡片视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 工坊浏览列表条目。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopListItem {

    /** 工坊物品 ID（Steam publishedfileid） */
    private String publishedFileId;
    /** 物品标题 */
    private String title;
    /** 缩略图 URL（http/https） */
    private String previewUrl;
    /** 作者 Steam 昵称 */
    private String creator;
    /** 物品类型（0=社区物品，2=收藏集） */
    private int fileType;
    /** 物品类型中文说明 */
    private String fileTypeDesc;
    /** 浏览次数 */
    private long views;
    /** 订阅数 */
    private long subscriptions;
    /** 收藏数 */
    private long favorited;
    /** 标签列表（英文原文） */
    @Builder.Default
    private List<String> tags = new ArrayList<>();
}