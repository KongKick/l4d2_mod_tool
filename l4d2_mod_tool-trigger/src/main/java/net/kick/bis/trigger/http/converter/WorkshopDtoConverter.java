package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.WorkshopDetailViewDTO;
import net.kick.bis.api.dto.WorkshopDownloadItemDTO;
import net.kick.bis.api.dto.WorkshopGroupDTO;
import net.kick.bis.api.dto.WorkshopItemDTO;
import net.kick.bis.api.dto.WorkshopListDTO;
import net.kick.bis.api.dto.WorkshopListItemDTO;
import net.kick.bis.api.dto.WorkshopTranslateResponseDTO;
import net.kick.bis.api.dto.WorkshopUpdateCheckResponseDTO;
import net.kick.bis.domain.download.model.valobj.DownloadRequest;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopList;
import net.kick.bis.domain.workshop.model.valobj.WorkshopListItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslationResult;
import net.kick.bis.domain.workshop.model.valobj.WorkshopUpdateResult;
import net.kick.bis.types.enums.DownloadSourceEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 创意工坊领域模型 ↔ API DTO 的映射。
 *
 * <p>负责浏览列表、详情、链接解析结果的转换；下载条目在这里转成公共下载模块的
 * {@link DownloadRequest}（source=workshop），下载任务本身由 DownloadDtoConverter 负责。
 */
@Component
public class WorkshopDtoConverter {

    // ==================== domain → DTO ====================

    /** 更新检测结果：字段一一对应 */
    public WorkshopUpdateCheckResponseDTO toUpdateCheckDTO(WorkshopUpdateResult result) {
        if (result == null) {
            return null;
        }
        WorkshopUpdateCheckResponseDTO dto = new WorkshopUpdateCheckResponseDTO();
        BeanUtils.copyProperties(result, dto);
        return dto;
    }

    /** 工坊翻译结果：字段一一对应；失败时 text 已经是原文 */
    public WorkshopTranslateResponseDTO toTranslateDTO(WorkshopTranslationResult result) {
        if (result == null) {
            return null;
        }
        WorkshopTranslateResponseDTO dto = new WorkshopTranslateResponseDTO();
        BeanUtils.copyProperties(result, dto);
        return dto;
    }

    /** 工坊条目；null 入参返回 null */
    public WorkshopItemDTO toItemDTO(WorkshopItem item) {
        if (item == null) {
            return null;
        }
        WorkshopItemDTO itemDTO = new WorkshopItemDTO();
        BeanUtils.copyProperties(item, itemDTO);
        return itemDTO;
    }

    /** 条目列表；null 入参返回 null（保持原接口返回 null 的语义） */
    public List<WorkshopItemDTO> toItemDTOList(List<WorkshopItem> items) {
        if (items == null) {
            return null;
        }
        List<WorkshopItemDTO> itemDTOS = new ArrayList<>(items.size());
        for (WorkshopItem item : items) {
            itemDTOS.add(toItemDTO(item));
        }
        return itemDTOS;
    }

    /** 解析分组：main 与 items 需要逐项映射 */
    public WorkshopGroupDTO toGroupDTO(WorkshopGroup group) {
        if (group == null) {
            return null;
        }
        WorkshopGroupDTO groupDTO = new WorkshopGroupDTO();
        BeanUtils.copyProperties(group, groupDTO, "main", "items");
        groupDTO.setMain(toItemDTO(group.getMain()));
        groupDTO.setItems(toItemDTOList(group.getItems()));
        return groupDTO;
    }

    /** 解析分组列表 */
    public List<WorkshopGroupDTO> toGroupDTOList(List<WorkshopGroup> groups) {
        List<WorkshopGroupDTO> result = new ArrayList<>();
        if (groups == null) {
            return result;
        }
        for (WorkshopGroup group : groups) {
            result.add(toGroupDTO(group));
        }
        return result;
    }

    /** 浏览列表条目 */
    public WorkshopListItemDTO toListItemDTO(WorkshopListItem item) {
        if (item == null) {
            return null;
        }
        WorkshopListItemDTO itemDTO = new WorkshopListItemDTO();
        BeanUtils.copyProperties(item, itemDTO);
        return itemDTO;
    }

    /** 浏览列表：items 逐项映射 */
    public WorkshopListDTO toListDTO(WorkshopList workshopList) {
        if (workshopList == null) {
            return null;
        }
        WorkshopListDTO listDTO = new WorkshopListDTO();
        BeanUtils.copyProperties(workshopList, listDTO, "items");
        List<WorkshopListItemDTO> itemDTOS = new ArrayList<>();
        if (workshopList.getItems() != null) {
            for (WorkshopListItem item : workshopList.getItems()) {
                itemDTOS.add(toListItemDTO(item));
            }
        }
        listDTO.setItems(itemDTOS);
        return listDTO;
    }

    /** 详情视图：main 与 items 需要逐项映射 */
    public WorkshopDetailViewDTO toDetailViewDTO(WorkshopDetailView detailView) {
        if (detailView == null) {
            return null;
        }
        WorkshopDetailViewDTO detailViewDTO = new WorkshopDetailViewDTO();
        BeanUtils.copyProperties(detailView, detailViewDTO, "main", "items");
        detailViewDTO.setMain(toItemDTO(detailView.getMain()));
        detailViewDTO.setItems(toItemDTOList(detailView.getItems()));
        return detailViewDTO;
    }

    // ==================== DTO → domain ====================

    /**
     * 工坊下载条目 → 公共下载请求。
     *
     * <p>文件名规则保持工坊习惯：&lt;工坊ID&gt;&lt;扩展名&gt;；同时把同工坊 ID 的旧文件
     * 交给公共下载模块在成功后清理，保证 addons 中只有一份该工坊 Mod。
     *
     * @param itemDTOs 前端回传的可下载条目
     * @param addonDir 目标 addons 目录
     * @return 下载请求列表；null 元素与无 fileUrl 的条目会被跳过
     */
    public List<DownloadRequest> toDownloadRequests(List<WorkshopDownloadItemDTO> itemDTOs, String addonDir) {
        List<DownloadRequest> result = new ArrayList<>();
        if (itemDTOs == null) {
            return result;
        }
        for (WorkshopDownloadItemDTO itemDTO : itemDTOs) {
            if (itemDTO == null || StringUtils.isBlank(itemDTO.getFileUrl())) {
                continue;
            }
            String workshopId = StringUtils.defaultIfBlank(itemDTO.getPublishedFileId(), "unknown");
            result.add(DownloadRequest.builder()
                    .source(DownloadSourceEnum.WORKSHOP)
                    .sourceId(workshopId)
                    .title(itemDTO.getTitle())
                    .fileUrl(itemDTO.getFileUrl())
                    .fileName(buildWorkshopFileName(workshopId, itemDTO.getFilename()))
                    .saveDir(addonDir)
                    .expectedSize(itemDTO.getFileSize())
                    .cleanupPattern("unknown".equals(workshopId) ? null : workshopId + ".*")
                    .build());
        }
        return result;
    }

    /**
     * 工坊文件名：&lt;工坊ID&gt;&lt;扩展名&gt;，扩展名只接受 1~8 位字母数字，否则回退 .vpk。
     */
    private String buildWorkshopFileName(String workshopId, String originalName) {
        String ext = ".vpk";
        if (StringUtils.isNotBlank(originalName)) {
            int index = originalName.lastIndexOf('.');
            if (index >= 0 && index < originalName.length() - 1) {
                String candidate = originalName.substring(index);
                if (candidate.matches("\\.[A-Za-z0-9]{1,8}")) {
                    ext = candidate.toLowerCase();
                }
            }
        }
        return workshopId + ext;
    }
}
