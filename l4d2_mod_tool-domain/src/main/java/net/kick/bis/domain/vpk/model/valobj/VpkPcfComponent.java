package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：PCF 粒子系统下挂的单个组件（渲染器 / 初始化器 / 操作符 / 发射器 / 子粒子等）的只读结构。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 粒子组件：元素名、元素类型、functionName 与其余属性。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：列表只读使用。
 */
@Getter
@AllArgsConstructor
public final class VpkPcfComponent {

    /** 组件元素名 */
    private final String name;

    /** 元素类型，例如 DmeParticleOperator */
    private final String type;

    /** 函数名（functionName 属性），决定组件行为；没有时回退元素名 */
    private final String functionName;

    /** 组件的其余属性（含数值、向量、字符串等） */
    private final List<VpkPcfProperty> properties;
}