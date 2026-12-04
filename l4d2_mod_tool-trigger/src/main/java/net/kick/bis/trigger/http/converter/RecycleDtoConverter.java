package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.RecycleItemResponseDTO;
import net.kick.bis.api.dto.RecycleRestorePlanResponseDTO;
import net.kick.bis.api.dto.RecycleRestoreResultResponseDTO;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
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
                    .corrupt(summary.isCorrupt())
                    .error(summary.getError())
                    .build());
        }
        return result;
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
