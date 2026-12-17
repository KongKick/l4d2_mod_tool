package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：.phy 物理碰撞文件中单个碰撞体的参数。
 * 所属领域：vpk。
 * 边界：只描述解码结果，不持有碰撞网格。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 物理碰撞体：一个模型可以有多个碰撞体（分段物理）。
 *
 * <p>数值来自碰撞体记录末尾的参数块，文件里没有写的项为 null。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：无状态。
 */
@Getter
@AllArgsConstructor
public final class VpkPhySolid {

    /** 碰撞体下标 */
    private final int index;

    /** 碰撞体名称，如 w_katana_phys */
    private final String name;

    /** 碰撞体记录的数据长度（字节，不含开头的长度字段） */
    private final int dataLength;

    /** 质量；文件未写时为 null */
    private final Double mass;

    /** 表面材质类型，如 sword、flesh、default；文件未写时为 null */
    private final String surfaceProp;

    /** 线性阻尼；文件未写时为 null */
    private final Double damping;

    /** 旋转阻尼；文件未写时为 null */
    private final Double rotDamping;

    /** 惯性系数；文件未写时为 null */
    private final Double inertia;

    /** 体积；文件未写时为 null */
    private final Double volume;
}
