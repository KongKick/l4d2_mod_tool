package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 内 Source 引擎模型（.mdl + .vvd + .vtx）的只读预览元信息。
 * 所属领域：vpk。
 * 边界：只描述解码结果与网格二进制数据的布局，不持有 VPK 路径、顶点数组或磁盘状态。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * Source 模型只读预览。
 *
 * <p>网格本体不放在这里：前端通过 {@code meshVertexOffset / meshIndexOffset} 等字段，
 * 从配套的二进制接口中切出每个网格的顶点与索引。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：列表只读使用，不在服务层缓存。
 */
@Getter
@AllArgsConstructor
public final class VpkModelPreview {

    /** 是否解析成功；失败时只有路径、文件大小与 reason 有意义 */
    private final boolean decodable;

    /** 无法解析时的原因说明；成功时为 null */
    private final String reason;

    /** 用户点击的条目路径（可能是 .mdl / .vvd / .vtx 中的任意一个） */
    private final String path;

    /** 同名 .mdl 的内部路径（结构定义） */
    private final String mdlPath;

    /** 同名 .vvd 的内部路径（顶点数据）；不存在时为 null */
    private final String vvdPath;

    /** 实际使用的 .vtx 内部路径（索引数据，优先 .dx90.vtx）；不存在时为 null */
    private final String vtxPath;

    /** 同名 .phy 的内部路径（物理碰撞体）；不存在时为 null */
    private final String phyPath;

    /** .mdl 文件大小（字节） */
    private final long mdlSize;

    /** MDL 格式版本，L4D2 为 49 */
    private final int formatVersion;

    /** MDL 校验值，与 .vvd / .vtx / .phy 的校验值一致时说明四个文件属于同一个模型 */
    private final long checksum;

    /** MDL 内部记录的模型名 */
    private final String modelName;

    /** MDL 标志位（STATIC_PROP 等） */
    private final int flags;

    /** 解码过程中出现的非致命问题（如索引越界被跳过），用于提示数据不完整 */
    private final List<String> warnings;

    /** LOD0 顶点总数 */
    private final int vertexCount;

    /** LOD0 三角形总数 */
    private final int triangleCount;

    /** 因索引越界被跳过的三角形数量 */
    private final int skippedTriangleCount;

    /** 骨骼数量 */
    private final int boneCount;

    /** 骨骼列表（绑定姿势），最多 MAX_BONES 个 */
    private final List<VpkModelBone> bones;

    /** 部件列表（Body 部件 → 模型 → 网格的层级拍平后的两层） */
    private final List<VpkModelPart> parts;

    /** 材质列表，下标即 MDL 贴图下标 */
    private final List<VpkModelMaterial> materials;

    /** 序列（动画）总数 */
    private final int sequenceCount;

    /** 序列名称列表（最多 MAX_SEQUENCES 个） */
    private final List<String> sequences;

    /** 模型包围盒最小 X */
    private final double minX;

    /** 模型包围盒最小 Y */
    private final double minY;

    /** 模型包围盒最小 Z */
    private final double minZ;

    /** 模型包围盒最大 X */
    private final double maxX;

    /** 模型包围盒最大 Y */
    private final double maxY;

    /** 模型包围盒最大 Z */
    private final double maxZ;
}
