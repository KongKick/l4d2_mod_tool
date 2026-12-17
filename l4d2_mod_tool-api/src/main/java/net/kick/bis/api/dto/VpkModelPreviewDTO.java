package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 内 Source 模型（.mdl / .vvd / .vtx）的只读预览元信息。
 * 使用方：GET /api/v1/mods/vpk/model 与编辑会话读取接口。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** VPK 内 Source 模型预览结果 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkModelPreviewDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 是否解析成功 */
    private Boolean decodable;
    /** 解析失败原因；成功时为 null */
    private String reason;
    /** 用户点击的条目路径（.mdl / .vvd / .vtx 之一） */
    private String path;
    /** 同名 .mdl 的内部路径 */
    private String mdlPath;
    /** 同名 .vvd 的内部路径；不存在时为 null */
    private String vvdPath;
    /** 实际使用的 .vtx 内部路径；不存在时为 null */
    private String vtxPath;
    /** 同名 .phy 的内部路径；不存在时为 null */
    private String phyPath;
    /** .mdl 文件大小（字节） */
    private Long mdlSize;
    /** MDL 格式版本，L4D2 为 49 */
    private Integer formatVersion;
    /** MDL 校验值 */
    private Long checksum;
    /** MDL 内部记录的模型名 */
    private String modelName;
    /** MDL 标志位 */
    private Integer flags;
    /** 解码过程中的非致命问题 */
    private List<String> warnings;
    /** LOD0 顶点总数 */
    private Integer vertexCount;
    /** LOD0 三角形总数 */
    private Integer triangleCount;
    /** 因索引越界被跳过的三角形数量 */
    private Integer skippedTriangleCount;
    /** 骨骼数量 */
    private Integer boneCount;
    /** 骨骼列表（绑定姿势） */
    private List<VpkModelBoneDTO> bones;
    /** 部件列表 */
    private List<VpkModelPartDTO> parts;
    /** 材质列表，下标即 MDL 贴图下标 */
    private List<VpkModelMaterialDTO> materials;
    /** 动画序列总数 */
    private Integer sequenceCount;
    /** 序列名称列表 */
    private List<String> sequences;
    /** 包围盒最小 X */
    private Double minX;
    /** 包围盒最小 Y */
    private Double minY;
    /** 包围盒最小 Z */
    private Double minZ;
    /** 包围盒最大 X */
    private Double maxX;
    /** 包围盒最大 Y */
    private Double maxY;
    /** 包围盒最大 Z */
    private Double maxZ;
}
