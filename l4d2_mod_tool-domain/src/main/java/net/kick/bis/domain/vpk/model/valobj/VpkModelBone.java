package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：Source 模型预览中的单根骨骼（绑定姿势）。
 * 所属领域：vpk。
 * 边界：只描述解码结果，不持有变换矩阵。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 模型骨骼：用于在预览里叠加显示骨架。
 *
 * <p>坐标是绑定姿势下的世界坐标（后端已沿父骨骼链累加旋转与位移，Source 坐标系 Z 轴向上），
 * 前端直接把子骨骼与父骨骼的位置连成线段即可。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：无状态。
 */
@Getter
@AllArgsConstructor
public final class VpkModelBone {

    /** 骨骼下标 */
    private final int index;

    /** 骨骼名称，如 ValveBiped.Bip01_Head1 */
    private final String name;

    /** 父骨骼下标；根骨骼为 -1 */
    private final int parent;

    /** 绑定姿势下的世界坐标 X */
    private final float x;

    /** 绑定姿势下的世界坐标 Y */
    private final float y;

    /** 绑定姿势下的世界坐标 Z */
    private final float z;
}
