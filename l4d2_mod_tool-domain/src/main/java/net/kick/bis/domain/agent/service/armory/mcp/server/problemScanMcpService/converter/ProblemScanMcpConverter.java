package net.kick.bis.domain.agent.service.armory.mcp.server.problemScanMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：ProblemScanSession 转为精简视图：候选与临时禁用名单各最多 60 个并带截断标记。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.problemScanMcpService.valobj.McpProblemScanItem;
import net.kick.bis.domain.agent.service.armory.mcp.server.problemScanMcpService.valobj.McpProblemScanSession;
import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;
import net.kick.bis.domain.problemScan.model.entity.ProblemScanItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 问题查找会话 → MCP 返回对象。
 */
public final class ProblemScanMcpConverter {

    /** 名单返回上限 */
    private static final int MAX_NAMES = 60;

    private ProblemScanMcpConverter() {
    }

    public static McpProblemScanSession toView(ProblemScanSession source) {
        if (source == null) {
            return McpProblemScanSession.builder().build();
        }
        List<ProblemScanItem> candidates = source.getCurrentCandidates() == null
                ? List.of() : source.getCurrentCandidates().stream().filter(Objects::nonNull).toList();
        List<ProblemScanItem> disabled = source.getCurrentDisabled() == null
                ? List.of() : source.getCurrentDisabled().stream().filter(Objects::nonNull).toList();

        List<String> candidateNames = names(candidates);
        List<String> disabledNames = names(disabled);

        return McpProblemScanSession.builder()
                .status(source.getStatus() == null ? null : source.getStatus().getValue())
                .statusDesc(source.getStatus() == null ? null : source.getStatus().getDesc())
                .active(source.isActive())
                .found(source.isFound())
                .round(source.getRound())
                .rootDir(source.getRootDir())
                .startedAt(source.getStartedAt())
                .updatedAt(source.getUpdatedAt())
                .message(source.getMessage())
                .suspiciousMod(toItem(source.getSuspiciousMod()))
                .originalCount(source.getOriginalEnabled() == null ? 0 : source.getOriginalEnabled().size())
                .candidateCount(candidates.size())
                .candidateNames(candidateNames)
                .candidateNamesTruncated(candidates.size() > candidateNames.size())
                .disabledCount(disabled.size())
                .disabledNames(disabledNames)
                .disabledNamesTruncated(disabled.size() > disabledNames.size())
                .build();
    }

    private static List<String> names(List<ProblemScanItem> items) {
        List<String> result = new ArrayList<>();
        for (ProblemScanItem item : items) {
            if (result.size() >= MAX_NAMES) {
                break;
            }
            if (item != null) {
                result.add(item.getName());
            }
        }
        return result;
    }

    private static McpProblemScanItem toItem(ProblemScanItem source) {
        if (source == null) {
            return null;
        }
        List<String> tags = new ArrayList<>();
        if (source.getSecondaryTags() != null) {
            source.getSecondaryTags().stream().filter(Objects::nonNull).forEach(tags::add);
        }
        return McpProblemScanItem.builder()
                .name(source.getName())
                .title(source.getDisplayTitle())
                .primaryTag(source.getPrimaryTag())
                .secondaryTags(tags)
                .build();
    }
}