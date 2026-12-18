package net.kick.bis.domain.agent.service.armory.mcp.server.modLoadOrderMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：addonlist.txt 加载顺序的精简视图（最多返回前 300 个条目）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * addonlist.txt 加载顺序。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModLoadOrder {

    /** addonlist.txt 是否存在 */
    private boolean exists;

    /** 文件中的条目总数 */
    private int totalCount;

    /** 条目列表是否被截断（仅返回前 300 个） */
    private boolean namesTruncated;

    /** 条目文件名顺序（可能包含已失效/已禁用条目的旧记录） */
    @Builder.Default
    private List<String> names = new ArrayList<>();
}