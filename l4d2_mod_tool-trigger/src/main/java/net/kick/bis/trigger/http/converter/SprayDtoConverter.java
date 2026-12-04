package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.SprayExportResultDTO;
import net.kick.bis.api.dto.SprayInstallResultDTO;
import net.kick.bis.api.dto.SprayPreviewDTO;
import net.kick.bis.domain.spray.model.valobj.SprayExportResult;
import net.kick.bis.domain.spray.model.valobj.SprayInstallResult;
import net.kick.bis.domain.spray.model.valobj.SprayPreview;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

/**
 * 喷漆领域模型 → API DTO 的映射。
 *
 * <p>预览、导出、安装三个结果对象字段与 DTO 完全一致，直接拷贝，空值语义保持不变。
 */
@Component
public class SprayDtoConverter {

    /** 预览结果；null 入参返回 null */
    public SprayPreviewDTO toPreviewDTO(SprayPreview preview) {
        if (preview == null) {
            return null;
        }
        SprayPreviewDTO previewDTO = new SprayPreviewDTO();
        BeanUtils.copyProperties(preview, previewDTO);
        return previewDTO;
    }

    /** 导出结果；null 入参返回 null */
    public SprayExportResultDTO toExportResultDTO(SprayExportResult result) {
        if (result == null) {
            return null;
        }
        SprayExportResultDTO resultDTO = new SprayExportResultDTO();
        BeanUtils.copyProperties(result, resultDTO);
        return resultDTO;
    }

    /** 安装结果；null 入参返回 null */
    public SprayInstallResultDTO toInstallResultDTO(SprayInstallResult result) {
        if (result == null) {
            return null;
        }
        SprayInstallResultDTO resultDTO = new SprayInstallResultDTO();
        BeanUtils.copyProperties(result, resultDTO);
        return resultDTO;
    }
}
