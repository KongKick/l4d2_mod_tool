package net.kick.bis.domain.agent.service.armory.mcp.server.problemScanMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：问题 Mod 二分查找条目摘要。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 排查条目摘要。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpProblemScanItem {

    /** VPK 文件名 */
    private String name;

    /** 展示标题（取不到时为文件名） */
    private String title;

    /** 一级标签 */
    private String primaryTag;

    /** 二级标签 */
    @Builder.Default
    private List<String> secondaryTags = new ArrayList<>();
}