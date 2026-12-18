package net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：回收站领域对象转为 MCP 精简视图：列表最多 100 条、详情内文件最多 50 条、计划明细与恢复消息最多 100 条。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleItemDetail;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleItemSummary;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleListResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleRestorePlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj.McpRecycleRestoreResult;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemDetail;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.domain.recycle.model.valobj.RecycleManifest;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestorePlan;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestoreResult;
import net.kick.bis.types.enums.RecycleKindEnum;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 回收站领域对象 → MCP 返回对象。
 */
public final class RecycleMcpConverter {

    private static final int MAX_LIST_ITEMS = 100;
    private static final int MAX_DETAIL_FILES = 50;
    private static final int MAX_PLAN_ITEMS = 100;
    private static final int MAX_MESSAGES = 100;

    private RecycleMcpConverter() {
    }

    public static McpRecycleListResult toListResult(List<RecycleItemSummary> source) {
        List<RecycleItemSummary> all = source == null ? List.of() : source.stream().filter(Objects::nonNull).toList();
        List<McpRecycleItemSummary> items = new ArrayList<>();
        for (RecycleItemSummary item : all) {
            if (items.size() >= MAX_LIST_ITEMS) {
                break;
            }
            items.add(toSummary(item));
        }
        return McpRecycleListResult.builder()
                .total(all.size())
                .itemsReturned(items.size())
                .itemsTruncated(all.size() > items.size())
                .items(items)
                .build();
    }

    private static McpRecycleItemSummary toSummary(RecycleItemSummary source) {
        return McpRecycleItemSummary.builder()
                .id(source.getId())
                .kind(source.getKind() == null ? null : source.getKind().getValue())
                .kindDesc(source.getKind() == null ? null : source.getKind().getDesc())
                .title(source.getTitle())
                .originalName(source.getOriginalName())
                .originalPath(source.getOriginalPath())
                .originalLocation(source.getOriginalLocation())
                .sizeBytes(source.getSizeBytes())
                .fileCount(source.getFileCount())
                .deletedAt(source.getDeletedAt())
                .corrupt(source.isCorrupt())
                .error(source.getError())
                .build();
    }

    public static McpRecycleItemDetail toDetail(RecycleItemDetail source) {
        if (source == null) {
            return McpRecycleItemDetail.builder().build();
        }
        RecycleManifest manifest = source.getManifest();
        McpRecycleItemDetail.McpRecycleItemDetailBuilder builder = McpRecycleItemDetail.builder()
                .id(source.getId())
                .kind(source.getKind() == null ? null : source.getKind().getValue())
                .kindDesc(source.getKind() == null ? null : source.getKind().getDesc())
                .title(source.getTitle())
                .originalName(source.getOriginalName())
                .originalPath(source.getOriginalPath())
                .originalLocation(source.getOriginalLocation())
                .originalRoot(source.getOriginalRoot())
                .sizeBytes(source.getSizeBytes())
                .fileCount(source.getFileCount())
                .deletedAt(source.getDeletedAt())
                .corrupt(source.isCorrupt())
                .error(source.getError())
                .manifestPresent(manifest != null);
        if (manifest == null) {
            return builder.build();
        }
        if (manifest.getMod() != null) {
            RecycleManifest.ModPayload mod = manifest.getMod();
            List<String> tags = new ArrayList<>();
            if (mod.getSecondaryTags() != null) {
                mod.getSecondaryTags().stream().filter(Objects::nonNull).forEach(tags::add);
            }
            builder.primaryTag(mod.getPrimaryTag())
                    .secondaryTags(tags)
                    .hidden(mod.isHidden());
            if (mod.getLoadOrder() != null) {
                builder.loadOrder(McpRecycleItemDetail.LoadOrder.builder()
                        .name(mod.getLoadOrder().getName())
                        .value(mod.getLoadOrder().getValue())
                        .index(mod.getLoadOrder().getIndex())
                        .build());
            }
        }
        if (manifest.getSnapshot() != null) {
            RecycleManifest.SnapshotPayload snapshot = manifest.getSnapshot();
            builder.snapshot(McpRecycleItemDetail.Snapshot.builder()
                    .snapshotId(snapshot.getSnapshotId())
                    .name(snapshot.getName())
                    .type(snapshot.getType())
                    .createdAt(snapshot.getCreatedAt())
                    .itemCount(snapshot.getItemCount())
                    .hasAddonList(snapshot.isHasAddonList())
                    .build());
        }
        List<RecycleManifest.PayloadFile> files = manifest.getFiles() == null
                ? List.of() : manifest.getFiles().stream().filter(Objects::nonNull).toList();
        List<McpRecycleItemDetail.PayloadFile> payloadFiles = new ArrayList<>();
        for (RecycleManifest.PayloadFile file : files) {
            if (payloadFiles.size() >= MAX_DETAIL_FILES) {
                break;
            }
            payloadFiles.add(McpRecycleItemDetail.PayloadFile.builder()
                    .name(file.getName())
                    .size(file.getSize())
                    .sidecar(file.isSidecar())
                    .build());
        }
        builder.payloadFilesTotal(files.size())
                .payloadFilesTruncated(files.size() > payloadFiles.size())
                .payloadFiles(payloadFiles);
        return builder.build();
    }

    public static McpRecycleRestorePlan toPlan(RecycleRestorePlan source) {
        if (source == null) {
            return McpRecycleRestorePlan.builder().build();
        }
        List<RecycleRestorePlan.PlanItem> all = source.getItems() == null
                ? List.of() : source.getItems().stream().filter(Objects::nonNull).toList();
        List<McpRecycleRestorePlan.PlanItem> items = new ArrayList<>();
        for (RecycleRestorePlan.PlanItem item : all) {
            if (items.size() >= MAX_PLAN_ITEMS) {
                break;
            }
            items.add(McpRecycleRestorePlan.PlanItem.builder()
                    .id(item.getId())
                    .kind(item.getKind() == null ? null : item.getKind().getValue())
                    .title(item.getTitle())
                    .targetPath(item.getTargetPath())
                    .conflict(item.isConflict())
                    .restorable(item.isRestorable())
                    .detail(item.getDetail())
                    .build());
        }
        return McpRecycleRestorePlan.builder()
                .targetRoot(source.getTargetRoot())
                .hasConflict(source.isHasConflict())
                .restorableCount(source.getRestorableCount())
                .conflictCount(source.getConflictCount())
                .blockedCount(source.getBlockedCount())
                .itemsTotal(all.size())
                .itemsTruncated(all.size() > items.size())
                .items(items)
                .build();
    }

    public static McpRecycleRestoreResult toRestoreResult(RecycleRestoreResult source) {
        if (source == null) {
            return McpRecycleRestoreResult.builder().build();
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
        return McpRecycleRestoreResult.builder()
                .restored(source.getRestored())
                .skipped(source.getSkipped())
                .failed(source.getFailed())
                .messagesTotal(all.size())
                .messagesTruncated(all.size() > messages.size())
                .messages(messages)
                .build();
    }
}