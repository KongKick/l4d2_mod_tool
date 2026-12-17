package net.kick.bis.trigger.http.converter;

/*
 * 文件职责：VPK 领域模型 → API DTO 的映射。
 * 所属层：trigger.http.converter。
 * 关键依赖：Spring BeanUtils（仅顶层字段）、domain 的 VPK 值对象。
 * 数据流：Controller 调领域服务 → Converter 映射 → Response。
 * GraalVM：VpkContent、VpkContentEntry、VpkTextFile 等源对象已在 NativeHintsConfig 登记。
 */

import net.kick.bis.api.dto.VpkBspBoundsDTO;
import net.kick.bis.api.dto.VpkBspClassCountDTO;
import net.kick.bis.api.dto.VpkBspEntityDTO;
import net.kick.bis.api.dto.VpkBspLumpDTO;
import net.kick.bis.api.dto.VpkBspPreviewDTO;
import net.kick.bis.api.dto.VpkBspPropertyDTO;
import net.kick.bis.api.dto.VpkBspTextureDTO;
import net.kick.bis.api.dto.VpkCommitResultResponseDTO;
import net.kick.bis.api.dto.VpkContentResponseDTO;
import net.kick.bis.api.dto.VpkEditFileResponseDTO;
import net.kick.bis.api.dto.VpkEditSessionResponseDTO;
import net.kick.bis.api.dto.VpkEntryDTO;
import net.kick.bis.api.dto.VpkModelBoneDTO;
import net.kick.bis.api.dto.VpkModelMaterialDTO;
import net.kick.bis.api.dto.VpkModelMeshDTO;
import net.kick.bis.api.dto.VpkModelPartDTO;
import net.kick.bis.api.dto.VpkModelPreviewDTO;
import net.kick.bis.api.dto.VpkNavAreaDTO;
import net.kick.bis.api.dto.VpkNavBoundsDTO;
import net.kick.bis.api.dto.VpkNavLadderDTO;
import net.kick.bis.api.dto.VpkNavPreviewDTO;
import net.kick.bis.api.dto.VpkPackResultDTO;
import net.kick.bis.api.dto.VpkPcfComponentDTO;
import net.kick.bis.api.dto.VpkPcfPreviewDTO;
import net.kick.bis.api.dto.VpkPcfPropertyDTO;
import net.kick.bis.api.dto.VpkPcfSystemDTO;
import net.kick.bis.api.dto.VpkPhyInfoDTO;
import net.kick.bis.api.dto.VpkPhySolidDTO;
import net.kick.bis.api.dto.VpkTextFileDTO;
import net.kick.bis.api.dto.VpkUnpackResultDTO;
import net.kick.bis.api.dto.VpkVtfPreviewDTO;
import net.kick.bis.domain.vpk.model.valobj.VpkBspBounds;
import net.kick.bis.domain.vpk.model.valobj.VpkBspClassCount;
import net.kick.bis.domain.vpk.model.valobj.VpkBspEntity;
import net.kick.bis.domain.vpk.model.valobj.VpkBspLump;
import net.kick.bis.domain.vpk.model.valobj.VpkBspPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkBspProperty;
import net.kick.bis.domain.vpk.model.valobj.VpkBspTexture;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkContentEntry;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkModelBone;
import net.kick.bis.domain.vpk.model.valobj.VpkModelMaterial;
import net.kick.bis.domain.vpk.model.valobj.VpkModelMesh;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPart;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPhyInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkPhySolid;
import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkNavArea;
import net.kick.bis.domain.vpk.model.valobj.VpkNavBounds;
import net.kick.bis.domain.vpk.model.valobj.VpkNavLadder;
import net.kick.bis.domain.vpk.model.valobj.VpkNavPreview;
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

    /** BSP 地图文件预览：嵌套结构逐层转换，避免 BeanUtils 拷贝嵌套集合 */
    public VpkBspPreviewDTO toBspPreviewDTO(VpkBspPreview preview) {
        if (preview == null) {
            return null;
        }
        VpkBspPreviewDTO dto = new VpkBspPreviewDTO();
        BeanUtils.copyProperties(preview, dto,
                "bounds", "mapProperties", "entityClasses", "entities", "textures", "lumps");
        dto.setBounds(toBspBoundsDTO(preview.getBounds()));
        dto.setMapProperties(preview.getMapProperties().stream().map(this::toBspPropertyDTO).toList());
        dto.setEntityClasses(preview.getEntityClasses().stream().map(this::toBspClassCountDTO).toList());
        dto.setEntities(preview.getEntities().stream().map(this::toBspEntityDTO).toList());
        dto.setTextures(preview.getTextures().stream().map(this::toBspTextureDTO).toList());
        dto.setLumps(preview.getLumps().stream().map(this::toBspLumpDTO).toList());
        return dto;
    }

    private VpkBspBoundsDTO toBspBoundsDTO(VpkBspBounds bounds) {
        if (bounds == null) {
            return null;
        }
        VpkBspBoundsDTO dto = new VpkBspBoundsDTO();
        BeanUtils.copyProperties(bounds, dto);
        return dto;
    }

    private VpkBspPropertyDTO toBspPropertyDTO(VpkBspProperty property) {
        VpkBspPropertyDTO dto = new VpkBspPropertyDTO();
        BeanUtils.copyProperties(property, dto);
        return dto;
    }

    private VpkBspClassCountDTO toBspClassCountDTO(VpkBspClassCount classCount) {
        VpkBspClassCountDTO dto = new VpkBspClassCountDTO();
        BeanUtils.copyProperties(classCount, dto);
        return dto;
    }

    private VpkBspEntityDTO toBspEntityDTO(VpkBspEntity entity) {
        VpkBspEntityDTO dto = new VpkBspEntityDTO();
        BeanUtils.copyProperties(entity, dto, "properties");
        dto.setProperties(entity.getProperties().stream().map(this::toBspPropertyDTO).toList());
        return dto;
    }

    private VpkBspTextureDTO toBspTextureDTO(VpkBspTexture texture) {
        VpkBspTextureDTO dto = new VpkBspTextureDTO();
        BeanUtils.copyProperties(texture, dto);
        return dto;
    }

    private VpkBspLumpDTO toBspLumpDTO(VpkBspLump lump) {
        VpkBspLumpDTO dto = new VpkBspLumpDTO();
        BeanUtils.copyProperties(lump, dto);
        return dto;
    }

    /** NAV 导航网格预览：嵌套结构逐层转换，避免 BeanUtils 拷贝嵌套集合 */
    public VpkNavPreviewDTO toNavPreviewDTO(VpkNavPreview preview) {
        if (preview == null) {
            return null;
        }
        VpkNavPreviewDTO dto = new VpkNavPreviewDTO();
        BeanUtils.copyProperties(preview, dto, "bounds", "areas", "ladders");
        dto.setBounds(toNavBoundsDTO(preview.getBounds()));
        dto.setAreas(preview.getAreas().stream().map(this::toNavAreaDTO).toList());
        dto.setLadders(preview.getLadders().stream().map(this::toNavLadderDTO).toList());
        return dto;
    }

    private VpkNavBoundsDTO toNavBoundsDTO(VpkNavBounds bounds) {
        if (bounds == null) {
            return null;
        }
        VpkNavBoundsDTO dto = new VpkNavBoundsDTO();
        BeanUtils.copyProperties(bounds, dto);
        return dto;
    }

    private VpkNavAreaDTO toNavAreaDTO(VpkNavArea area) {
        VpkNavAreaDTO dto = new VpkNavAreaDTO();
        BeanUtils.copyProperties(area, dto);
        return dto;
    }

    private VpkNavLadderDTO toNavLadderDTO(VpkNavLadder ladder) {
        VpkNavLadderDTO dto = new VpkNavLadderDTO();
        BeanUtils.copyProperties(ladder, dto);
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

    /** 模型预览：嵌套结构逐层转换，避免 BeanUtils 拷贝嵌套集合 */
    public VpkModelPreviewDTO toModelPreviewDTO(VpkModelPreview preview) {
        if (preview == null) {
            return null;
        }
        VpkModelPreviewDTO dto = new VpkModelPreviewDTO();
        BeanUtils.copyProperties(preview, dto, "bones", "parts", "materials");
        dto.setBones(preview.getBones().stream().map(this::toModelBoneDTO).toList());
        dto.setParts(preview.getParts().stream().map(this::toModelPartDTO).toList());
        dto.setMaterials(preview.getMaterials().stream().map(this::toModelMaterialDTO).toList());
        return dto;
    }

    private VpkModelBoneDTO toModelBoneDTO(VpkModelBone bone) {
        VpkModelBoneDTO dto = new VpkModelBoneDTO();
        BeanUtils.copyProperties(bone, dto);
        return dto;
    }

    private VpkModelPartDTO toModelPartDTO(VpkModelPart part) {
        VpkModelPartDTO dto = new VpkModelPartDTO();
        BeanUtils.copyProperties(part, dto, "meshes");
        dto.setMeshes(part.getMeshes().stream().map(this::toModelMeshDTO).toList());
        return dto;
    }

    private VpkModelMeshDTO toModelMeshDTO(VpkModelMesh mesh) {
        VpkModelMeshDTO dto = new VpkModelMeshDTO();
        BeanUtils.copyProperties(mesh, dto);
        return dto;
    }

    private VpkModelMaterialDTO toModelMaterialDTO(VpkModelMaterial material) {
        VpkModelMaterialDTO dto = new VpkModelMaterialDTO();
        BeanUtils.copyProperties(material, dto);
        return dto;
    }

    /** 物理碰撞文件信息：嵌套结构逐层转换，避免 BeanUtils 拷贝嵌套集合 */
    public VpkPhyInfoDTO toPhyInfoDTO(VpkPhyInfo info) {
        if (info == null) {
            return null;
        }
        VpkPhyInfoDTO dto = new VpkPhyInfoDTO();
        BeanUtils.copyProperties(info, dto, "solids");
        dto.setSolids(info.getSolids().stream().map(this::toPhySolidDTO).toList());
        return dto;
    }

    private VpkPhySolidDTO toPhySolidDTO(VpkPhySolid solid) {
        VpkPhySolidDTO dto = new VpkPhySolidDTO();
        BeanUtils.copyProperties(solid, dto);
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