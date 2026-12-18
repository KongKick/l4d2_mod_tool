package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：工坊物品远端更新时间批量查询结果，列出查到的条目与查不到的 ID。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 工坊物品远端更新时间批量查询结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopUpdateTimes {

    /** 去重后请求查询的 ID 总数 */
    private int requestedCount;
    /** 查到更新时间的条目数 */
    private int foundCount;
    /** 查到的条目列表（保持请求 ID 顺序） */
    @Builder.Default
    private List<McpWorkshopUpdateTimeEntry> entries = new ArrayList<>();
    /** 查不到、已下架或数据源不可用的 ID 列表（保持请求顺序） */
    @Builder.Default
    private List<String> missingIds = new ArrayList<>();
}