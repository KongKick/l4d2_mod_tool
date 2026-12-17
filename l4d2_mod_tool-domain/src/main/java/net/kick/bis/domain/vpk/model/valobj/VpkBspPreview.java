package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 内 .bsp 地图文件的只读结构预览结果。
 * 所属领域：vpk。
 * 边界：只描述解析结果，不持有 VPK 路径或磁盘状态。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * BSP 地图只读结构预览。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：列表只读使用，不在服务层缓存。
 */
@Getter
@AllArgsConstructor
public final class VpkBspPreview {

    /** VPK 内部路径 */
    private final String path;

    /** BSP 文件完整大小（字节） */
    private final long fileSize;

    /** BSP 格式版本号，例如 21 */
    private final int formatVersion;

    /** 是否解析成功 */
    private final boolean decodable;

    /** 无法解析时的原因说明；成功时为 null */
    private final String reason;

    /** 实体数量（不含 worldspawn） */
    private final int entityCount;

    /** 实体类型数量 */
    private final int entityClassCount;

    /** 不同材质名总数 */
    private final int textureTotalCount;

    /** 材质列表是否因数量过多被截断 */
    private final boolean texturesTruncated;

    /** 实体明细列表是否被截断 */
    private final boolean entityListTruncated;

    private final int planeCount;
    private final int vertexCount;
    private final int faceCount;
    private final int modelCount;
    private final int brushCount;
    private final int leafCount;
    private final int nodeCount;
    private final int areaCount;
    private final int cubemapCount;
    private final int overlayCount;

    /** 世界模型包围盒；无法读取时为 null */
    private final VpkBspBounds bounds;

    /** worldspawn 地图属性 */
    private final List<VpkBspProperty> mapProperties;

    /** 实体类型统计（按数量倒序） */
    private final List<VpkBspClassCount> entityClasses;

    /** 主要实体明细（已排除 func_detail 等地形笔刷实体） */
    private final List<VpkBspEntity> entities;

    /** 材质/贴图列表 */
    private final List<VpkBspTexture> textures;

    /** 非空 lump 概览 */
    private final List<VpkBspLump> lumps;
}