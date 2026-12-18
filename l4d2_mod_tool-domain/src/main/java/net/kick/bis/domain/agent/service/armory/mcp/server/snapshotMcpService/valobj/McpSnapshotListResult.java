package net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：快照列表结果（最多返回 100 条并带截断标记）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 快照列表结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpSnapshotListResult {

    /** 快照总数 */
    private int total;
    /** 本次返回数量 */
    private int itemsReturned;
    /** 是否截断 */
    private boolean itemsTruncated;
    /** 快照摘要列表 */
    @Builder.Default
    private List<McpSnapshotSummary> snapshots = new ArrayList<>();
}