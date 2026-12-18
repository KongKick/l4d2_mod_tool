package net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：稍后再看列表结果，带总数与截断标记，避免条目过多撑爆模型上下文。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 稍后再看列表结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWatchLaterList {

    /** 列表总条数（截断前） */
    private int total;
    /** 本次返回的条数 */
    private int returned;
    /** 是否因超过上限而截断（true 表示只返回前 returned 条） */
    private boolean truncated;
    /** 条目列表（按加入时间倒序） */
    @Builder.Default
    private List<McpWatchLaterItem> items = new ArrayList<>();
}