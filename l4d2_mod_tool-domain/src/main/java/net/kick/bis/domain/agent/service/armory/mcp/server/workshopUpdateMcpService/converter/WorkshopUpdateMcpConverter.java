package net.kick.bis.domain.agent.service.armory.mcp.server.workshopUpdateMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：把 WorkshopUpdateResult 转换为 MCP 返回 DTO。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.workshopUpdateMcpService.valobj.McpWorkshopUpdateResult;
import net.kick.bis.domain.workshop.model.valobj.WorkshopUpdateResult;

import java.util.ArrayList;

/**
 * 工坊更新检测 MCP 转换器。
 */
public final class WorkshopUpdateMcpConverter {

    private WorkshopUpdateMcpConverter() {
    }

    /**
     * 领域更新检测结果 → MCP 更新检测结果。
     */
    public static McpWorkshopUpdateResult toResult(WorkshopUpdateResult source) {
        if (source == null) {
            return McpWorkshopUpdateResult.builder()
                    .checked(false)
                    .message("更新检测未返回结果")
                    .build();
        }
        return McpWorkshopUpdateResult.builder()
                .checked(source.isChecked())
                .checkedCount(source.getCheckedCount())
                .updateCount(source.getUpdateCount())
                .unavailableCount(source.getUnavailableCount())
                .failedCount(source.getFailedCount())
                .files(source.getFiles() == null ? new ArrayList<>() : new ArrayList<>(source.getFiles()))
                .checkedAt(source.getCheckedAt())
                .checkedAtMillis(source.getCheckedAtMillis())
                .message(source.getMessage())
                .build();
    }
}