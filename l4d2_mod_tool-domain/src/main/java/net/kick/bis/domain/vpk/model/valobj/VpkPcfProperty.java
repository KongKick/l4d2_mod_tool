package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：PCF 属性键值对的只读展示结构（值已格式化为可读文本）。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 单个属性：属性名 + 格式化后的展示值。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：不可变。
 */
@Getter
@AllArgsConstructor
public final class VpkPcfProperty {

    /** 属性名（字符串表里的原始名称） */
    private final String name;

    /** 格式化后的值文本 */
    private final String value;
}