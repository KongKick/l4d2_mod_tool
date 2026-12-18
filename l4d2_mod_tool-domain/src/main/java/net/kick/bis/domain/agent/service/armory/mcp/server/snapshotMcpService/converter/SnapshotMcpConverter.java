package net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：快照领域对象转为 MCP 精简视图：列表最多 100 条、计划动作最多 100 条、阻断/警告最多 50 条、恢复消息最多 100 条。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj.McpSnapshotListResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj.McpSnapshotRestorePlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj.McpSnapshotRestoreResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj.McpSnapshotSummary;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreAction;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestorePlan;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreResult;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 快照领域对象 → MCP 返回对象。
 */
public final class SnapshotMcpConverter {

    private static final int MAX_SNAPSHOTS = 100;
    private static final int MAX_ACTIONS = 100;
    private static final int MAX_BLOCKERS = 50;
    private static final int MAX_WARNINGS = 50;
    private static final int MAX_MESSAGES = 100;
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private SnapshotMcpConverter() {
    }

    public static McpSnapshotSummary toSummary(SnapshotSummary source) {
        if (source == null) {
            return null;
        }
        return McpSnapshotSummary.builder()
                .id(source.getId())
                .name(source.getName())
                .type(source.getType() == null ? null : source.getType().getValue())
                .typeDesc(source.getType() == null ? null : source.getType().getDesc())
                .createdAt(source.getCreatedAt())
                .updatedAt(source.getUpdatedAt() == null
                        ? null : TIME_FMT.format(Instant.ofEpochMilli(source.getUpdatedAt())))
                .sourceRoot(source.getSourceRoot())
                .itemCount(source.getItemCount())
                .totalBytes(source.getTotalBytes())
                .hasAddonList(Boolean.TRUE.equals(source.getHasAddonList()))
                .corrupt(Boolean.TRUE.equals(source.getCorrupt()))
                .error(source.getError())
                .build();
    }

    public static McpSnapshotListResult toListResult(List<SnapshotSummary> source) {
        List<SnapshotSummary> all = source == null ? List.of() : source.stream().filter(Objects::nonNull).toList();
        List<McpSnapshotSummary> snapshots = new ArrayList<>();
        for (SnapshotSummary summary : all) {
            if (snapshots.size() >= MAX_SNAPSHOTS) {
                break;
            }
            snapshots.add(toSummary(summary));
        }
        return McpSnapshotListResult.builder()
                .total(all.size())
                .itemsReturned(snapshots.size())
                .itemsTruncated(all.size() > snapshots.size())
                .snapshots(snapshots)
                .build();
    }

    public static McpSnapshotRestorePlan toPlan(SnapshotRestorePlan source) {
        if (source == null) {
            return McpSnapshotRestorePlan.builder().build();
        }
        List<SnapshotRestoreAction> allActions = source.getActions() == null
                ? List.of() : source.getActions().stream().filter(Objects::nonNull).toList();
        List<McpSnapshotRestorePlan.Action> actions = new ArrayList<>();
        for (SnapshotRestoreAction action : allActions) {
            if (actions.size() >= MAX_ACTIONS) {
                break;
            }
            actions.add(McpSnapshotRestorePlan.Action.builder()
                    .kind(action.getKind() == null ? null : action.getKind().getValue())
                    .kindDesc(action.getKind() == null ? null : action.getKind().getDesc())
                    .modName(action.getModName())
                    .fileName(action.getFileName())
                    .detail(action.getDetail())
                    .sizeBytes(action.getSizeBytes())
                    .build());
        }
        List<String> allBlockers = source.getBlockers() == null ? List.of() : source.getBlockers();
        List<String> blockers = new ArrayList<>();
        for (String blocker : allBlockers) {
            if (blockers.size() >= MAX_BLOCKERS) {
                break;
            }
            if (blocker != null) {
                blockers.add(blocker);
            }
        }
        List<String> allWarnings = source.getWarnings() == null ? List.of() : source.getWarnings();
        List<String> warnings = new ArrayList<>();
        for (String warning : allWarnings) {
            if (warnings.size() >= MAX_WARNINGS) {
                break;
            }
            if (warning != null) {
                warnings.add(warning);
            }
        }
        return McpSnapshotRestorePlan.builder()
                .snapshotId(source.getSnapshotId())
                .type(source.getType() == null ? null : source.getType().getValue())
                .typeDesc(source.getType() == null ? null : source.getType().getDesc())
                .executable(source.isExecutable())
                .enableCount(source.getEnableCount())
                .disableCount(source.getDisableCount())
                .restoreCount(source.getRestoreCount())
                .skipCount(source.getSkipCount())
                .missingCount(source.getMissingCount())
                .actionsTotal(allActions.size())
                .actionsTruncated(allActions.size() > actions.size())
                .actions(actions)
                .blockers(blockers)
                .blockersTruncated(allBlockers.size() > blockers.size())
                .warnings(warnings)
                .warningsTruncated(allWarnings.size() > warnings.size())
                .build();
    }

    public static McpSnapshotRestoreResult toRestoreResult(SnapshotRestoreResult source) {
        if (source == null) {
            return McpSnapshotRestoreResult.builder().build();
        }
        List<String> all = source.getMessages() == null ? List.of() : source.getMessages();
        List<String> messages = new ArrayList<>();
        for (String message : all) {
            if (messages.size() >= MAX_MESSAGES) {
                break;
            }
            if (message != null) {
                messages.add(message);
            }
        }
        return McpSnapshotRestoreResult.builder()
                .snapshotId(source.getSnapshotId())
                .enabled(source.getEnabled())
                .disabled(source.getDisabled())
                .restored(source.getRestored())
                .missing(source.getMissing())
                .messagesTotal(all.size())
                .messagesTruncated(all.size() > messages.size())
                .messages(messages)
                .build();
    }
}