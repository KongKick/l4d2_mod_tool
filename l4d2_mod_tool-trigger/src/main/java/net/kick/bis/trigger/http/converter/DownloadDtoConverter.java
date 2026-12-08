package net.kick.bis.trigger.http.converter;

/*
 * 文件职责：公共下载模块的领域模型 ↔ API DTO 映射。
 * 所属层：trigger.http.converter。
 * 关键依赖：domain.download 的 DownloadTask。
 * 数据流：DownloadTask.status 是枚举、DTO 是字符串，统一在这里取 value。
 */

import net.kick.bis.api.dto.DownloadDeleteResultDTO;
import net.kick.bis.api.dto.DownloadTaskDTO;
import net.kick.bis.api.dto.DownloadTaskDetailDTO;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.domain.download.model.valobj.DownloadTask;
import net.kick.bis.domain.download.model.valobj.DownloadTaskDetail;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 下载任务领域模型 ↔ DTO 的映射。
 *
 * <p>来源与状态在 domain 是枚举、DTO 是字符串，统一在这里取 value。
 */
@Component
public class DownloadDtoConverter {

    /**
     * 下载任务快照 → DTO。
     *
     * @param task 领域任务
     * @return DTO；null 入参返回 null
     */
    public DownloadTaskDTO toTaskDTO(DownloadTask task) {
        if (task == null) {
            return null;
        }
        DownloadTaskDTO taskDTO = new DownloadTaskDTO();
        BeanUtils.copyProperties(task, taskDTO, "source", "status");
        taskDTO.setSource(task.getSource() == null ? null : task.getSource().getValue());
        taskDTO.setStatus(task.getStatus() == null ? null : task.getStatus().getValue());
        return taskDTO;
    }

    /**
     * 下载任务列表 → DTO 列表。
     *
     * @param tasks 领域任务列表
     * @return DTO 列表；null 入参返回空列表
     */
    public List<DownloadTaskDTO> toTaskDTOList(List<DownloadTask> tasks) {
        List<DownloadTaskDTO> result = new ArrayList<>();
        if (tasks == null) {
            return result;
        }
        for (DownloadTask task : tasks) {
            result.add(toTaskDTO(task));
        }
        return result;
    }

    /**
     * 下载任务详情 → DTO；任务快照复用列表口径。
     *
     * @param detail 领域详情结果
     * @return DTO；null 入参返回 null
     */
    public DownloadTaskDetailDTO toDetailDTO(DownloadTaskDetail detail) {
        if (detail == null) {
            return null;
        }
        DownloadTaskDetailDTO dto = new DownloadTaskDetailDTO();
        BeanUtils.copyProperties(detail, dto, "task", "sources", "secondaryTags", "previews", "workshopTags");
        dto.setTask(toTaskDTO(detail.getTask()));
        dto.setSources(detail.getSources() == null ? new ArrayList<>() : detail.getSources());
        dto.setSecondaryTags(detail.getSecondaryTags() == null ? new ArrayList<>() : detail.getSecondaryTags());
        dto.setPreviews(detail.getPreviews() == null ? new ArrayList<>() : detail.getPreviews());
        dto.setWorkshopTags(detail.getWorkshopTags() == null ? new ArrayList<>() : detail.getWorkshopTags());
        return dto;
    }

    /**
     * 删除结果 → DTO，候选列表逐项映射。     *
     * @param result 领域结果
     * @return DTO；null 入参返回 null
     */
    public DownloadDeleteResultDTO toDeleteResultDTO(DownloadDeleteResult result) {
        if (result == null) {
            return null;
        }
        return DownloadDeleteResultDTO.builder()
                .deleted(result.isDeleted())
                .needChoose(result.isNeedChoose())
                .message(result.getMessage())
                .candidates(toCandidateDTOList(result.getCandidates()))
                .build();
    }

    private List<DownloadDeleteResultDTO.FileLocateCandidateDTO> toCandidateDTOList(List<FileLocateCandidate> candidates) {
        List<DownloadDeleteResultDTO.FileLocateCandidateDTO> result = new ArrayList<>();
        if (candidates == null) {
            return result;
        }
        for (FileLocateCandidate candidate : candidates) {
            result.add(DownloadDeleteResultDTO.FileLocateCandidateDTO.builder()
                    .path(candidate.getPath())
                    .fileName(candidate.getFileName())
                    .sizeBytes(candidate.getSizeBytes())
                    .reason(candidate.getReason() == null ? null : candidate.getReason().getDesc())
                    .confident(candidate.isConfident())
                    .build());
        }
        return result;
    }
}
