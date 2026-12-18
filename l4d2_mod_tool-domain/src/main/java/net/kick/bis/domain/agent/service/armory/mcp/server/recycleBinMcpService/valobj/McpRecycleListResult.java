package net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：回收站列表视图（最多返回 100 条并带截断标记）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 回收站列表结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpRecycleListResult {

    /** 条目总数 */
    private int total;

    /** 本次返回的条目数 */
    private int itemsReturned;

    /** 是否被截断（total > 返回数） */
    private boolean itemsTruncated;

    /** 条目摘要列表 */
    @Builder.Default
    private List<McpRecycleItemSummary> items = new ArrayList<>();
}