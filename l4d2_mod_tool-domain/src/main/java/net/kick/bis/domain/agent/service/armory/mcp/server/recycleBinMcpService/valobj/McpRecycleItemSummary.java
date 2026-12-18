package net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：回收站条目摘要视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 回收站条目摘要。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpRecycleItemSummary {

    /** 条目 ID */
    private String id;

    /** 类型：mod / snapshot / backup */
    private String kind;

    /** 类型中文描述 */
    private String kindDesc;

    /** 展示名称 */
    private String title;

    /** 原始文件名或快照 ID */
    private String originalName;

    /** 原始绝对路径 */
    private String originalPath;

    /** Mod 原位置：root / disabled / workshop；快照为 null */
    private String originalLocation;

    /** 占用字节数 */
    private long sizeBytes;

    /** 条目内文件数 */
    private int fileCount;

    /** 移入回收站时间（ISO-8601） */
    private String deletedAt;

    /** 条目目录或清单是否缺失/损坏；true 时只能彻底删除 */
    private boolean corrupt;

    /** 损坏原因；正常为 null */
    private String error;
}