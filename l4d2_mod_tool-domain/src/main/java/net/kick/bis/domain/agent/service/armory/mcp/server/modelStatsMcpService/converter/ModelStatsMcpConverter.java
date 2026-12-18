package net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：ModelStatsResult 转为精简视图：Mod 明细保留前 30 个，每个 Mod 仅附带面数最高的前 5 个模型。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.valobj.McpModelStat;
import net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.valobj.McpModelStatsResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.valobj.McpModModelStats;
import net.kick.bis.domain.mod.model.valobj.ModelStat;
import net.kick.bis.domain.mod.model.valobj.ModelStatsResult;
import net.kick.bis.domain.mod.model.valobj.ModModelStats;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 模型统计 → MCP 返回对象。
 */
public final class ModelStatsMcpConverter {

    /** 返回的 Mod 数量上限 */
    private static final int MAX_ITEMS = 30;

    /** 每个 Mod 返回的模型数量上限 */
    private static final int MAX_MODELS_PER_MOD = 5;

    private ModelStatsMcpConverter() {
    }

    public static McpModelStatsResult toResult(ModelStatsResult source) {
        if (source == null) {
            return McpModelStatsResult.builder().build();
        }
        List<ModModelStats> all = source.getItems() == null ? List.of() : source.getItems();
        List<McpModModelStats> items = new ArrayList<>();
        for (ModModelStats item : all) {
            if (item == null) {
                continue;
            }
            if (items.size() >= MAX_ITEMS) {
                break;
            }
            items.add(toModStats(item));
        }
        return McpModelStatsResult.builder()
                .totalMods(source.getTotalMods())
                .totalModels(source.getTotalModels())
                .totalVertices(source.getTotalVertices())
                .totalTriangles(source.getTotalTriangles())
                .durationMs(source.getDurationMs())
                .itemsReturned(items.size())
                .itemsTruncated(all.size() > items.size())
                .items(items)
                .build();
    }

    private static McpModModelStats toModStats(ModModelStats source) {
        List<ModelStat> models = new ArrayList<>();
        if (source.getModels() != null) {
            source.getModels().stream().filter(Objects::nonNull).forEach(models::add);
        }
        models.sort(Comparator.comparingInt(ModelStat::getTriangles).reversed());
        List<McpModelStat> topModels = models.stream()
                .limit(MAX_MODELS_PER_MOD)
                .map(stat -> McpModelStat.builder()
                        .path(stat.getPath())
                        .vertices(stat.getVertices())
                        .triangles(stat.getTriangles())
                        .message(stat.getMessage())
                        .build())
                .toList();
        return McpModModelStats.builder()
                .fileName(source.getFileName())
                .title(source.getTitle())
                .location(source.getLocation() == null ? null : source.getLocation().getDesc())
                .modelCount(source.getModelCount())
                .totalVertices(source.getTotalVertices())
                .totalTriangles(source.getTotalTriangles())
                .message(source.getMessage())
                .topModels(topModels)
                .build();
    }
}