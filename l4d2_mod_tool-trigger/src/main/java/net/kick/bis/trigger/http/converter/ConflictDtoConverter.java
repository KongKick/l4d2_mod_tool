package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.ConflictFileInfoDTO;
import net.kick.bis.api.dto.ConflictGroupDTO;
import net.kick.bis.api.dto.ConflictResultDTO;
import net.kick.bis.api.dto.ConflictTextPreviewDTO;
import net.kick.bis.api.dto.ConflictVpkDTO;
import net.kick.bis.domain.conflict.model.valobj.ConflictFileInfo;
import net.kick.bis.domain.conflict.model.valobj.ConflictGroup;
import net.kick.bis.domain.conflict.model.valobj.ConflictResult;
import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;
import net.kick.bis.domain.conflict.model.valobj.ConflictVpk;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 冲突检测领域模型 → API DTO 的映射。
 *
 * <p>conflictGroups / vpkFiles 需要逐项映射；severity、location 在 domain 是枚举、
 * DTO 是字符串，BeanUtils 不会自动转换，这里统一忽略后显式取 value。
 */
@Component
public class ConflictDtoConverter {

    /** 冲突检测结果；conflictGroups 为空或 null 时返回空列表 */
    public ConflictResultDTO toDTO(ConflictResult result) {
        if (result == null) {
            return null;
        }
        ConflictResultDTO resultDTO = new ConflictResultDTO();
        BeanUtils.copyProperties(result, resultDTO, "conflictGroups");

        List<ConflictGroupDTO> groupDTOS = new ArrayList<>();
        if (result.getConflictGroups() != null) {
            for (ConflictGroup group : result.getConflictGroups()) {
                groupDTOS.add(toGroupDTO(group));
            }
        }
        resultDTO.setConflictGroups(groupDTOS);
        return resultDTO;
    }

    /** 文本预览：字段同名，直接复制 */
    public ConflictTextPreviewDTO toTextPreviewDTO(ConflictTextPreview preview) {
        if (preview == null) {
            return null;
        }
        ConflictTextPreviewDTO dto = new ConflictTextPreviewDTO();
        BeanUtils.copyProperties(preview, dto);
        return dto;
    }

    /** 冲突文件条目基础信息：字段同名，直接复制 */
    public ConflictFileInfoDTO toFileInfoDTO(ConflictFileInfo info) {
        if (info == null) {
            return null;
        }
        ConflictFileInfoDTO dto = new ConflictFileInfoDTO();
        BeanUtils.copyProperties(info, dto);
        return dto;
    }

    /** 冲突分组：vpkFiles 逐项映射，severity 取枚举 value */
    private ConflictGroupDTO toGroupDTO(ConflictGroup group) {
        if (group == null) {
            return null;
        }
        ConflictGroupDTO groupDTO = new ConflictGroupDTO();
        BeanUtils.copyProperties(group, groupDTO, "vpkFiles", "severity");
        groupDTO.setSeverity(group.getSeverity() == null ? null : group.getSeverity().getValue());

        List<ConflictVpkDTO> vpkDTOS = new ArrayList<>();
        if (group.getVpkFiles() != null) {
            for (ConflictVpk vpk : group.getVpkFiles()) {
                vpkDTOS.add(toVpkDTO(vpk));
            }
        }
        groupDTO.setVpkFiles(vpkDTOS);
        return groupDTO;
    }

    /** 冲突组中的单个 VPK；location 取枚举 value */
    private ConflictVpkDTO toVpkDTO(ConflictVpk vpk) {
        if (vpk == null) {
            return null;
        }
        ConflictVpkDTO vpkDTO = new ConflictVpkDTO();
        BeanUtils.copyProperties(vpk, vpkDTO, "location");
        vpkDTO.setLocation(vpk.getLocation() == null ? null : vpk.getLocation().getValue());
        return vpkDTO;
    }
}
