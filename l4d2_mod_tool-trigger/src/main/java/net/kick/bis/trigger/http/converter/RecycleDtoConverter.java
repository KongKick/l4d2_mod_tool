package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.RecycleItemDetailResponseDTO;
import net.kick.bis.api.dto.RecycleItemResponseDTO;
import net.kick.bis.api.dto.RecycleRestorePlanResponseDTO;
import net.kick.bis.api.dto.RecycleRestoreResultResponseDTO;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemDetail;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.domain.recycle.model.valobj.RecycleManifest;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestorePlan;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestoreResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 回收站 领域模型 → API DTO 的映射。
 *
 * <p>kind 是枚举，DTO 用字符串契约值；逐条计划与消息需要逐项映射。
 */
@Component
public class RecycleDtoConverter {

    /**
     * 条目列表。
     *
     * @param summaries 领域摘要列表
     * @return 响应列表；null 入参返回空列表
     */
    public List<RecycleItemResponseDTO> toItemDTOList(List<RecycleItemSummary> summaries) {
        List<RecycleItemResponseDTO> result = new ArrayList<>();
        if (summaries == null) {
            return result;
        }
        for (RecycleItemSummary summary : summaries) {
            if (summary == null) {
                continue;
            }
            result.add(RecycleItemResponseDTO.builder()
                    .id(summary.getId())
                    .kind(summary.getKind() == null ? null : summary.getKind().getValue())
                    .title(summary.getTitle())
                    .originalName(summary.getOriginalName())
                    .originalPath(summary.getOriginalPath())
                    .originalLocation(summary.getOriginalLocation())
                    .originalRoot(summary.getOriginalRoot())
                    .sizeBytes(summary.getSizeBytes())
                    .fileCount(summary.getFileCount())
                    .payloadDir(summary.getPayloadDir())
                    .deletedAt(summary.getDeletedAt())
                    .createdAt(summary.getCreatedAt())
                    .updatedAt(summary.getUpdatedAt())
                    .corrupt(summary.isCorrupt())
                    .error(summary.getError())
                    .build());
        }
        return result;
    }

    /**
     * 条目详情。
     *
     * <p>基础字段与列表一致；清单内的标签、addonlist、快照元数据与文件清单逐项映射。
     *
     * @param detail 领域详情
     * @return 响应；null 入参返回 null
     */
    public RecycleItemDetailResponseDTO toDetailDTO(RecycleItemDetail detail) {
        if (detail == null) {
            return null;
        }
        RecycleManifest manifest = detail.getManifest();
        return RecycleItemDetailResponseDTO.builder()
                .id(detail.getId())
                .kind(detail.getKind() == null ? null : detail.getKind().getValue())
                .title(detail.getTitle())
                .originalName(detail.getOriginalName())
                .originalPath(detail.getOriginalPath())
                .originalLocation(detail.getOriginalLocation())
                .originalRoot(detail.getOriginalRoot())
                .sizeBytes(detail.getSizeBytes())
                .fileCount(detail.getFileCount())
                .payloadDir(detail.getPayloadDir())
                .deletedAt(detail.getDeletedAt())
                .corrupt(detail.isCorrupt())
                .error(detail.getError())
                .files(toPayloadFiles(manifest))
                .mod(toModInfo(manifest))
                .snapshot(toSnapshotInfo(manifest))
                .build();
    }

    /** 条目内文件清单；清单缺失时返回 null，由前端展示「无记录」 */
    private List<RecycleItemDetailResponseDTO.PayloadFile> toPayloadFiles(RecycleManifest manifest) {
        if (manifest == null || manifest.getFiles() == null) {
            return null;
        }
        List<RecycleItemDetailResponseDTO.PayloadFile> files =
                new ArrayList<>(manifest.getFiles().size());
        for (RecycleManifest.PayloadFile file : manifest.getFiles()) {
            files.add(RecycleItemDetailResponseDTO.PayloadFile.builder()
                    .name(file.getName())
                    .size(file.getSize())
                    .sidecar(file.isSidecar())
                    .build());
        }
        return files;
    }

    /** Mod 清单信息；非 Mod 条目返回 null */
    private RecycleItemDetailResponseDTO.ModInfo toModInfo(RecycleManifest manifest) {
        if (manifest == null || manifest.getMod() == null) {
            return null;
        }
        RecycleManifest.ModPayload mod = manifest.getMod();
        RecycleManifest.LoadOrderEntry loadOrder = mod.getLoadOrder();
        return RecycleItemDetailResponseDTO.ModInfo.builder()
                .primaryTag(mod.getPrimaryTag())
                .secondaryTags(mod.getSecondaryTags() == null
                        ? new ArrayList<>()
                        : new ArrayList<>(mod.getSecondaryTags()))
                .hidden(mod.isHidden())
                .loadOrderValue(loadOrder == null ? null : loadOrder.getValue())
                .loadOrderIndex(loadOrder == null ? null : loadOrder.getIndex())
                .build();
    }

    /** 快照清单信息；非快照条目返回 null */
    private RecycleItemDetailResponseDTO.SnapshotInfo toSnapshotInfo(RecycleManifest manifest) {
        if (manifest == null || manifest.getSnapshot() == null) {
            return null;
        }
        RecycleManifest.SnapshotPayload snapshot = manifest.getSnapshot();
        return RecycleItemDetailResponseDTO.SnapshotInfo.builder()
                .snapshotId(snapshot.getSnapshotId())
                .name(snapshot.getName())
                .type(snapshot.getType())
                .createdAt(snapshot.getCreatedAt())
                .itemCount(snapshot.getItemCount())
                .hasAddonList(snapshot.isHasAddonList())
                .build();
    }

    /**
     * 恢复计划。
     *
     * @param plan 领域计划
     * @return 响应；null 入参返回 null
     */
    public RecycleRestorePlanResponseDTO toPlanDTO(RecycleRestorePlan plan) {
        if (plan == null) {
            return null;
        }
        List<RecycleRestorePlanResponseDTO.PlanItem> items = new ArrayList<>();
        if (plan.getItems() != null) {
            for (RecycleRestorePlan.PlanItem item : plan.getItems()) {
                items.add(RecycleRestorePlanResponseDTO.PlanItem.builder()
                        .id(item.getId())
                        .kind(item.getKind() == null ? null : item.getKind().getValue())
                        .title(item.getTitle())
                        .targetPath(item.getTargetPath())
                        .conflict(item.isConflict())
                        .restorable(item.isRestorable())
                        .detail(item.getDetail())
                        .build());
            }
        }
        return RecycleRestorePlanResponseDTO.builder()
                .items(items)
                .targetRoot(plan.getTargetRoot())
                .hasConflict(plan.isHasConflict())
                .restorableCount(plan.getRestorableCount())
                .conflictCount(plan.getConflictCount())
                .blockedCount(plan.getBlockedCount())
                .build();
    }

    /**
     * 恢复结果。
     *
     * @param result 领域结果
     * @return 响应；null 入参返回 null
     */
    public RecycleRestoreResultResponseDTO toResultDTO(RecycleRestoreResult result) {
        if (result == null) {
            return null;
        }
        return RecycleRestoreResultResponseDTO.builder()
                .restored(result.getRestored())
                .skipped(result.getSkipped())
                .failed(result.getFailed())
                .messages(result.getMessages() == null ? new ArrayList<>() : new ArrayList<>(result.getMessages()))
                .build();
    }
}
