package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个工坊物品的远端最后更新时间条目（ID + ISO 时间 + epoch 秒）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工坊物品远端更新时间。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopUpdateTimeEntry {

    /** 工坊物品 ID */
    private String workshopId;
    /** 远端最后更新时间（ISO-8601 字符串） */
    private String timeUpdated;
    /** 远端最后更新时间（epoch 秒） */
    private long timeUpdatedEpochSec;
}