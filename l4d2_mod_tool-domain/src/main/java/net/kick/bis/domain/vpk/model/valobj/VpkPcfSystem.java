package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：PCF 中单个粒子系统定义（DmeParticleSystemDefinition）的只读展示结构。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 粒子系统定义：自身属性 + 各类组件引用。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：列表只读使用。
 */
@Getter
@AllArgsConstructor
public final class VpkPcfSystem {

    /** 粒子系统元素名 */
    private final String name;

    /** 元素类型，通常为 DmeParticleSystemDefinition */
    private final String type;

    /** 引用的材质路径（material 属性），没有则为 null */
    private final String material;

    /** 系统自身其余标量/字符串属性 */
    private final List<VpkPcfProperty> properties;

    /** 渲染器列表（renderers） */
    private final List<VpkPcfComponent> renderers;

    /** 初始化器列表（initializers） */
    private final List<VpkPcfComponent> initializers;

    /** 操作符列表（operators） */
    private final List<VpkPcfComponent> operators;

    /** 发射器列表（emitters） */
    private final List<VpkPcfComponent> emitters;

    /** 子粒子系统列表（children） */
    private final List<VpkPcfComponent> children;

    /** 约束列表（constraints） */
    private final List<VpkPcfComponent> constraints;

    /** 力场列表（forces） */
    private final List<VpkPcfComponent> forces;
}