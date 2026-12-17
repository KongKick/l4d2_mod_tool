package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：Source 模型预览中的单个网格，记录它在二进制网格数据中的位置。
 * 所属领域：vpk。
 * 边界：只描述解码结果，不持有顶点或索引数组。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 模型网格：一个网格对应一个材质。
 *
 * <p>顶点与索引放在配套的二进制数据里，按本类的偏移切分：
 * 顶点从 {@code vertexOffset} 起共 {@code vertexCount} 个（每个 8 个 float：位置、法线、UV），
 * 索引从 {@code indexOffset} 起共 {@code indexCount} 个（每个 uint32，每 3 个构成一个三角形）。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：无状态。
 */
@Getter
@AllArgsConstructor
public final class VpkModelMesh {

    /** 所属 Body 部件下标 */
    private final int bodypartIndex;

    /** 所属模型变体下标 */
    private final int modelIndex;

    /** 模型内的网格下标 */
    private final int meshIndex;

    /** 材质下标，对应 VpkModelPreview.materials */
    private final int materialIndex;

    /** 材质名称（MDL 内记录的贴图名） */
    private final String materialName;

    /** 顶点在二进制数据中的起始下标（单位：顶点） */
    private final int vertexOffset;

    /** 顶点数量 */
    private final int vertexCount;

    /** 索引在二进制数据中的起始下标（单位：索引） */
    private final int indexOffset;

    /** 索引数量，恒为三角形数的 3 倍 */
    private final int indexCount;

    /** 三角形数量 */
    private final int triangleCount;
}
