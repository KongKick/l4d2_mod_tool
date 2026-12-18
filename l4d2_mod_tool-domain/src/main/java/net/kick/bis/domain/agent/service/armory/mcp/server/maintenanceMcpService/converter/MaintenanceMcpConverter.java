package net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：MaintenanceScanResult / MaintenanceCleanResult 转为 MCP 精简视图。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.valobj.McpMaintenanceCategory;
import net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.valobj.McpMaintenanceCleanResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.valobj.McpMaintenanceScanResult;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCategory;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCleanResult;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceScanResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 数据清理领域对象 → MCP 返回对象。
 */
public final class MaintenanceMcpConverter {

    private MaintenanceMcpConverter() {
    }

    public static McpMaintenanceScanResult toScanResult(MaintenanceScanResult source) {
        if (source == null) {
            return McpMaintenanceScanResult.builder().build();
        }
        List<McpMaintenanceCategory> categories = new ArrayList<>();
        if (source.getCategories() != null) {
            for (MaintenanceCategory category : source.getCategories()) {
                if (category != null) {
                    categories.add(toCategory(category));
                }
            }
        }
        return McpMaintenanceScanResult.builder()
                .categories(categories)
                .totalBytes(source.getTotalBytes())
                .totalCount(source.getTotalCount())
                .build();
    }

    public static McpMaintenanceCleanResult toCleanResult(MaintenanceCleanResult source) {
        if (source == null) {
            return McpMaintenanceCleanResult.builder().build();
        }
        return McpMaintenanceCleanResult.builder()
                .removedCount(source.getRemovedCount())
                .freedBytes(source.getFreedBytes())
                .cleanedCategories(source.getCleanedCategories() == null
                        ? new ArrayList<>() : new ArrayList<>(source.getCleanedCategories()))
                .failures(source.getFailures() == null
                        ? new ArrayList<>() : new ArrayList<>(source.getFailures()))
                .build();
    }

    private static McpMaintenanceCategory toCategory(MaintenanceCategory source) {
        List<String> samples = new ArrayList<>();
        if (source.getSamples() != null) {
            source.getSamples().stream().filter(Objects::nonNull).forEach(samples::add);
        }
        return McpMaintenanceCategory.builder()
                .key(source.getKey())
                .label(source.getLabel())
                .description(source.getDescription())
                .count(source.getCount())
                .bytes(source.getBytes())
                .cleanable(source.isCleanable())
                .samples(samples)
                .build();
    }
}