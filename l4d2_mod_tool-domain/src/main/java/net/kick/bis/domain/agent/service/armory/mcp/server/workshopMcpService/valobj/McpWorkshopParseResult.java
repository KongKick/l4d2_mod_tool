package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：工坊链接/ID 批量解析结果，分组列表按上限截断。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 工坊输入解析结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopParseResult {

    /** 解析出的分组列表（每个根条目一组） */
    @Builder.Default
    private List<McpWorkshopGroup> groups = new ArrayList<>();
    /** 分组总数（截断前） */
    private int groupsTotal;
    /** groups 是否因超过上限被截断 */
    private boolean groupsTruncated;
}