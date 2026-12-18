package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：工坊详情视图，含主物品、合集子项、图集与标签，各列表与描述按上限截断。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 创意工坊详情。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopDetail {

    /** 请求的根物品 ID（与输入 id 一致） */
    private String rootId;
    /** 根物品详情；解析失败时为 null */
    private McpWorkshopItem main;
    /** 合集子项/主物品副本（最多返回上限条数） */
    @Builder.Default
    private List<McpWorkshopItem> items = new ArrayList<>();
    /** 领域返回的子项总数（截断前） */
    private int itemsTotal;
    /** items 是否被截断 */
    private boolean itemsTruncated;
    /** 可下载条目数（领域值，基于完整 items 统计） */
    private int downloadableCount;
    /** 预览图 URL 列表（Steam 图集，最多返回上限条数） */
    @Builder.Default
    private List<String> previews = new ArrayList<>();
    /** previews 是否被截断 */
    private boolean previewsTruncated;
    /** 标签列表（英文原文，最多返回上限条数） */
    @Builder.Default
    private List<String> tags = new ArrayList<>();
    /** tags 是否被截断 */
    private boolean tagsTruncated;
}