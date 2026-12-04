package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.SnapshotRestoreActionDTO;
import net.kick.bis.api.dto.SnapshotRestorePlanDTO;
import net.kick.bis.api.dto.SnapshotRestoreResultDTO;
import net.kick.bis.api.dto.SnapshotSummaryDTO;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreAction;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestorePlan;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreResult;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 快照领域模型 → API DTO 的映射。
 *
 * <p>type / kind 在 domain 是枚举、DTO 是字符串，BeanUtils 不会自动转换，
 * 这里统一忽略后显式取 value，避免每个 Controller 各写一遍。
 */
@Component
public class SnapshotDtoConverter {

    /** 单个快照摘要；type 为 null（损坏清单）时 DTO 也保持 null */
    public SnapshotSummaryDTO toSummaryDTO(SnapshotSummary summary) {
        if (summary == null) {
            return null;
        }
        SnapshotSummaryDTO summaryDTO = new SnapshotSummaryDTO();
        BeanUtils.copyProperties(summary, summaryDTO, "type");
        summaryDTO.setType(summary.getType() == null ? null : summary.getType().getValue());
        return summaryDTO;
    }

    /** 快照摘要列表；null 入参返回空列表 */
    public List<SnapshotSummaryDTO> toSummaryDTOList(List<SnapshotSummary> summaries) {
        List<SnapshotSummaryDTO> result = new ArrayList<>();
        if (summaries == null) {
            return result;
        }
        for (SnapshotSummary summary : summaries) {
            result.add(toSummaryDTO(summary));
        }
        return result;
    }

    /** 恢复计划；actions 逐项映射，type / kind 取枚举 value */
    public SnapshotRestorePlanDTO toPlanDTO(SnapshotRestorePlan plan) {
        if (plan == null) {
            return null;
        }
        SnapshotRestorePlanDTO planDTO = new SnapshotRestorePlanDTO();
        BeanUtils.copyProperties(plan, planDTO, "actions", "type");
        planDTO.setType(plan.getType() == null ? null : plan.getType().getValue());

        List<SnapshotRestoreActionDTO> actionDTOS = new ArrayList<>();
        if (plan.getActions() != null) {
            for (SnapshotRestoreAction action : plan.getActions()) {
                SnapshotRestoreActionDTO actionDTO = new SnapshotRestoreActionDTO();
                BeanUtils.copyProperties(action, actionDTO, "kind");
                actionDTO.setKind(action.getKind() == null ? null : action.getKind().getValue());
                actionDTOS.add(actionDTO);
            }
        }
        planDTO.setActions(actionDTOS);
        return planDTO;
    }

    /** 恢复执行结果 */
    public SnapshotRestoreResultDTO toResultDTO(SnapshotRestoreResult result) {
        if (result == null) {
            return null;
        }
        SnapshotRestoreResultDTO resultDTO = new SnapshotRestoreResultDTO();
        BeanUtils.copyProperties(result, resultDTO);
        return resultDTO;
    }
}
