package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：模型材质及其基础贴图的解析结果。
 * 使用方：VpkModelPreviewDTO.materials。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 模型材质 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkModelMaterialDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 材质下标 */
    private Integer index;
    /** MDL 内记录的贴图名 */
    private String name;
    /** 材质文件（.vmt）的内部路径；找不到时为 null */
    private String vmtPath;
    /** 基础贴图（.vtf）的内部路径；找不到时为 null */
    private String texturePath;
    /** 状态：vmt-missing / vtf-missing / ready */
    private String status;
    /** 基础贴图所在的 VPK 说明；贴图找不到时为 null */
    private String textureSource;
    /** 颜色乘数 R 分量 */
    private Float tintR;
    /** 颜色乘数 G 分量 */
    private Float tintG;
    /** 颜色乘数 B 分量 */
    private Float tintB;
    /** 是否半透明 */
    private Boolean translucent;
    /** 是否使用 alpha 测试 */
    private Boolean alphaTest;
}
