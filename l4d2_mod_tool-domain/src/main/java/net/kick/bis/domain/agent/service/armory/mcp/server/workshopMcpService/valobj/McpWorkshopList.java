package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：工坊浏览列表结果，带页码、总数与截断标记。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 工坊浏览列表结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopList {

    /** 实际查询页码（小于 1 已归一为 1） */
    private int page;
    /** 上游返回的结果总数（不是本页条数） */
    private long total;
    /** 本页返回的条目数（截断后） */
    private int returned;
    /** 是否因超过单次返回上限而截断 */
    private boolean truncated;
    /** 本页条目列表 */
    @Builder.Default
    private List<McpWorkshopListItem> items = new ArrayList<>();
}