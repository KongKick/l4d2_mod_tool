package net.kick.bis.domain.agent.service.armory.mcp.server.modDetailMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个 Mod 详情的 MCP 视图：基础摘要 + 描述（截断）+ VPK 版本/条目数 + 地图战役/章节 + 工坊链接。
 * 说明：不返回预览图（data URL 体积巨大），只返回 previewAvailable 标记。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj.McpModEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Mod 详情（精简视图）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModDetail {

    /** Mod 基础摘要（与 listMods 单项一致） */
    private McpModEntity mod;

    /** Mod 描述（addoninfo/工坊描述），最多 2000 字符 */
    private String description;

    /** 描述是否因超长被截断 */
    private boolean descriptionTruncated;

    /** VPK 格式版本；未解析为 0 */
    private int vpkVersion;

    /** VPK 内部条目数；未解析或解析失败为 -1 */
    private int fileCount;

    /** 是否存在可读取的预览图（不返回图片内容本身） */
    private boolean previewAvailable;

    /** 地图战役名，多个用 " / " 连接；非地图或无法解析时为空串 */
    private String campaign;

    /** 地图章节列表；非地图时为空列表 */
    @Builder.Default
    private List<McpMissionChapter> chapters = new ArrayList<>();

    /** 创意工坊或作者提供的相关链接；没有时为 null */
    private String workshopUrl;
}