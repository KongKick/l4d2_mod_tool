package net.kick.bis.trigger.http.converter;

/*
 * 文件职责：VPK 领域模型 → API DTO 的映射。
 * 所属层：trigger.http.converter。
 * 关键依赖：Spring BeanUtils（仅顶层字段）、domain 的 VPK 值对象。
 * 数据流：Controller 调领域服务 → Converter 映射 → Response。
 * GraalVM：VpkContent、VpkContentEntry、VpkTextFile 等源对象已在 NativeHintsConfig 登记。
 */

import net.kick.bis.api.dto.VpkCommitResultResponseDTO;
import net.kick.bis.api.dto.VpkContentResponseDTO;
import net.kick.bis.api.dto.VpkEditFileResponseDTO;
import net.kick.bis.api.dto.VpkEditSessionResponseDTO;
import net.kick.bis.api.dto.VpkEntryDTO;
import net.kick.bis.api.dto.VpkPackResultDTO;
import net.kick.bis.api.dto.VpkPcfComponentDTO;
import net.kick.bis.api.dto.VpkPcfPreviewDTO;
import net.kick.bis.api.dto.VpkPcfPropertyDTO;
import net.kick.bis.api.dto.VpkPcfSystemDTO;
import net.kick.bis.api.dto.VpkTextFileDTO;
import net.kick.bis.api.dto.VpkUnpackResultDTO;
import net.kick.bis.api.dto.VpkVtfPreviewDTO;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkContentEntry;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfComponent;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfProperty;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfSystem;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;
import net.kick.bis.domain.vpk.model.valobj.VpkUnpackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.List;

/**
 * VPK 工具 / 浏览 / 编辑领域模型 → API DTO 的映射。
 *
 * <p>生命周期：Spring 单例（@Component），无状态。
 * 线程安全：只使用局部变量，可并发调用。
 */
@Component
public class VpkDtoConverter {

    /** 解包结果；null 入参返回 null */
    public VpkUnpackResultDTO toUnpackResultDTO(VpkUnpackResult result) {
        if (result == null) {
            return null;
        }
        VpkUnpackResultDTO resultDTO = new VpkUnpackResultDTO();
        BeanUtils.copyProperties(result, resultDTO);
        return resultDTO;
    }

    /** 打包结果；null 入参返回 null */
    public VpkPackResultDTO toPackResultDTO(VpkPackResult result) {
        if (result == null) {
            return null;
        }
        VpkPackResultDTO resultDTO = new VpkPackResultDTO();
        BeanUtils.copyProperties(result, resultDTO);
        return resultDTO;
    }

    /** 浏览内容响应；条目列表逐项映射，避免嵌套对象类型不一致 */
    public VpkContentResponseDTO toContentResponseDTO(VpkContent content) {
        if (content == null) {
            return null;
        }
        VpkContentResponseDTO dto = new VpkContentResponseDTO();
        BeanUtils.copyProperties(content, dto);
        List<VpkEntryDTO> entries = content.getEntries() == null
                ? List.of()
                : content.getEntries().stream().map(this::toEntryDTO).toList();
        dto.setEntries(entries);
        return dto;
    }

    /** 单个条目摘要 */
    public VpkEntryDTO toEntryDTO(VpkContentEntry entry) {
        if (entry == null) {
            return null;
        }
        VpkEntryDTO dto = new VpkEntryDTO();
        BeanUtils.copyProperties(entry, dto);
        return dto;
    }

    /** 文本条目 */
    public VpkTextFileDTO toTextFileDTO(VpkTextFile file) {
        if (file == null) {
            return null;
        }
        VpkTextFileDTO dto = new VpkTextFileDTO();
        BeanUtils.copyProperties(file, dto);
        return dto;
    }

    /** VTF 贴图预览：PNG 字节转 base64 供前端 data URL 使用 */
    public VpkVtfPreviewDTO toVtfPreviewDTO(VpkVtfPreview preview) {
        if (preview == null) {
            return null;
        }
        VpkVtfPreviewDTO dto = new VpkVtfPreviewDTO();
        BeanUtils.copyProperties(preview, dto);
        dto.setImageBase64(preview.getImagePng() == null
                ? null
                : Base64.getEncoder().encodeToString(preview.getImagePng()));
        return dto;
    }

    /** PCF 粒子文件预览：嵌套结构逐层转换，避免 BeanUtils 拷贝嵌套集合 */
    public VpkPcfPreviewDTO toPcfPreviewDTO(VpkPcfPreview preview) {
        if (preview == null) {
            return null;
        }
        VpkPcfPreviewDTO dto = new VpkPcfPreviewDTO();
        BeanUtils.copyProperties(preview, dto, "systems");
        dto.setSystems(preview.getSystems().stream().map(this::toPcfSystemDTO).toList());
        return dto;
    }

    private VpkPcfSystemDTO toPcfSystemDTO(VpkPcfSystem system) {
        VpkPcfSystemDTO dto = new VpkPcfSystemDTO();
        BeanUtils.copyProperties(system, dto,
                "properties", "renderers", "initializers", "operators",
                "emitters", "children", "constraints", "forces");
        dto.setProperties(system.getProperties().stream().map(this::toPcfPropertyDTO).toList());
        dto.setRenderers(toPcfComponents(system.getRenderers()));
        dto.setInitializers(toPcfComponents(system.getInitializers()));
        dto.setOperators(toPcfComponents(system.getOperators()));
        dto.setEmitters(toPcfComponents(system.getEmitters()));
        dto.setChildren(toPcfComponents(system.getChildren()));
        dto.setConstraints(toPcfComponents(system.getConstraints()));
        dto.setForces(toPcfComponents(system.getForces()));
        return dto;
    }

    private java.util.List<VpkPcfComponentDTO> toPcfComponents(
            java.util.List<VpkPcfComponent> components) {
        return components.stream().map(this::toPcfComponentDTO).toList();
    }

    private VpkPcfComponentDTO toPcfComponentDTO(VpkPcfComponent component) {
        VpkPcfComponentDTO dto = new VpkPcfComponentDTO();
        BeanUtils.copyProperties(component, dto, "properties");
        dto.setProperties(component.getProperties().stream().map(this::toPcfPropertyDTO).toList());
        return dto;
    }

    private VpkPcfPropertyDTO toPcfPropertyDTO(VpkPcfProperty property) {
        VpkPcfPropertyDTO dto = new VpkPcfPropertyDTO();
        BeanUtils.copyProperties(property, dto);
        return dto;
    }

    /** 编辑会话 */
    public VpkEditSessionResponseDTO toEditSessionDTO(VpkEditSessionInfo info) {
        if (info == null) {
            return null;
        }
        VpkEditSessionResponseDTO dto = new VpkEditSessionResponseDTO();
        BeanUtils.copyProperties(info, dto);
        return dto;
    }

    /** 工作区文件状态 */
    public VpkEditFileResponseDTO toEditFileDTO(VpkEditFileInfo info) {
        if (info == null) {
            return null;
        }
        VpkEditFileResponseDTO dto = new VpkEditFileResponseDTO();
        BeanUtils.copyProperties(info, dto);
        return dto;
    }

    /** 保存结果 */
    public VpkCommitResultResponseDTO toCommitResultDTO(VpkCommitResult result) {
        if (result == null) {
            return null;
        }
        VpkCommitResultResponseDTO dto = new VpkCommitResultResponseDTO();
        BeanUtils.copyProperties(result, dto);
        return dto;
    }
}