package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：一个工坊链接/ID 的解析分组视图（根物品 + 合集子项，子项列表按上限截断）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 创意工坊解析分组。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopGroup {

    /** 该组的根物品 ID */
    private String rootId;
    /** 根物品详情；输入无法解析时为 null */
    private McpWorkshopItem main;
    /** 合集子项/主物品副本列表（最多返回上限条数） */
    @Builder.Default
    private List<McpWorkshopItem> items = new ArrayList<>();
    /** 领域返回的子项总数（截断前） */
    private int itemsTotal;
    /** items 是否被截断 */
    private boolean itemsTruncated;
    /** 可下载条目数（领域值，基于完整 items 统计） */
    private int downloadableCount;
}