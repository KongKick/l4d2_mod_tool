package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：Source 模型预览中的“部件”，即 Body 部件下的一个模型变体。
 * 所属领域：vpk。
 * 边界：只描述解码结果，不持有顶点数据。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 模型部件：Body 部件（body）与模型变体（model）的组合。
 *
 * <p>一个 Body 部件可以包含多个模型变体（游戏内切换身材、配色时选择其一），
 * 预览时全部展示，由前端提供逐个开关。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：列表只读使用。
 */
@Getter
@AllArgsConstructor
public final class VpkModelPart {

    /** Body 部件下标 */
    private final int bodypartIndex;

    /** Body 部件名称，如 body、weapon */
    private final String bodypartName;

    /** 该部件下的模型变体下标 */
    private final int modelIndex;

    /** 模型变体名称（通常是源 SMD/DMX 文件名） */
    private final String modelName;

    /** 该变体在 LOD0 中的顶点数 */
    private final int vertexCount;

    /** 该变体的三角面数 */
    private final int triangleCount;

    /** 网格列表 */
    private final List<VpkModelMesh> meshes;
}
