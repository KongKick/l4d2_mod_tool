package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 内 .bsp 地图文件的只读结构预览。
 * 使用方：GET /api/v1/mods/vpk/bsp 与编辑会话读取接口。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** VPK 内 BSP 地图文件预览结果 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkBspPreviewDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目完整路径 */
    private String path;
    /** BSP 文件完整大小（字节） */
    private Long fileSize;
    /** BSP 格式版本号 */
    private Integer formatVersion;
    /** 是否解析成功 */
    private Boolean decodable;
    /** 解析失败原因 */
    private String reason;
    /** 实体数量（不含 worldspawn） */
    private Integer entityCount;
    /** 实体类型数量 */
    private Integer entityClassCount;
    /** 不同材质名总数 */
    private Integer textureTotalCount;
    /** 材质列表是否被截断 */
    private Boolean texturesTruncated;
    /** 实体明细列表是否被截断 */
    private Boolean entityListTruncated;
    private Integer planeCount;
    private Integer vertexCount;
    private Integer faceCount;
    private Integer modelCount;
    private Integer brushCount;
    private Integer leafCount;
    private Integer nodeCount;
    private Integer areaCount;
    private Integer cubemapCount;
    private Integer overlayCount;
    /** 世界模型包围盒 */
    private VpkBspBoundsDTO bounds;
    /** worldspawn 地图属性 */
    private List<VpkBspPropertyDTO> mapProperties;
    /** 实体类型统计 */
    private List<VpkBspClassCountDTO> entityClasses;
    /** 主要实体明细 */
    private List<VpkBspEntityDTO> entities;
    /** 材质/贴图列表 */
    private List<VpkBspTextureDTO> textures;
    /** 非空 lump 概览 */
    private List<VpkBspLumpDTO> lumps;
}