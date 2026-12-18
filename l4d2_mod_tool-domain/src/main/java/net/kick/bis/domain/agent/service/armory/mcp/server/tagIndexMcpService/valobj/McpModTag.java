package net.kick.bis.domain.agent.service.armory.mcp.server.tagIndexMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个 Mod 文件的本地自定义标签与隐藏状态视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Mod 标签与隐藏状态。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModTag {

    /** 文件名（原样返回请求的文件名） */
    private String fileName;
    /** 是否已在本地标签索引中（false 表示未自定义标签也未隐藏，展示时使用 VPK 自动识别结果） */
    private boolean indexed;
    /** 主标签；未设置时为空串 */
    private String primaryTag;
    /** 副标签列表 */
    @Builder.Default
    private List<String> secondaryTags = new ArrayList<>();
    /** 是否在软件列表中隐藏（仅影响界面展示，不影响游戏加载） */
    private boolean hidden;
}