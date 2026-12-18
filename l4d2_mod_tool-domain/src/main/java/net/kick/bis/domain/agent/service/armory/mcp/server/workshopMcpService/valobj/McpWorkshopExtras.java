package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：工坊详情增强信息（图集 / 标签 / 描述 / 作者 / 远端时间），各字段按上限截断。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 工坊详情增强信息。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopExtras {

    /** 预览图 URL 列表（最多返回上限条数） */
    @Builder.Default
    private List<String> previews = new ArrayList<>();
    /** previews 是否被截断 */
    private boolean previewsTruncated;
    /** 标签列表（英文原文，最多返回上限条数） */
    @Builder.Default
    private List<String> tags = new ArrayList<>();
    /** tags 是否被截断 */
    private boolean tagsTruncated;
    /** 物品描述（可能是 HTML/纯文本，过长会截断） */
    private String description;
    /** 描述是否被截断 */
    private boolean descriptionTruncated;
    /** 作者显示名 */
    private String creator;
    /** 远端最后更新时间（ISO-8601 字符串）；未知时为 null */
    private String timeUpdated;
    /** 远端最后更新时间（epoch 秒）；未知时为 null */
    private Long timeUpdatedEpochSec;
}