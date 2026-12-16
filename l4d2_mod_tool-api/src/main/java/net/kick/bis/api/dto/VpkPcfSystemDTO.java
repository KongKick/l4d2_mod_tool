package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 嵌套响应 DTO。
 * 职责：PCF 单个粒子系统定义的结构。
 * 使用方：VpkPcfPreviewDTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** PCF 粒子系统定义 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkPcfSystemDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 元素名 */
    private String name;
    /** 元素类型 */
    private String type;
    /** 材质路径 */
    private String material;
    /** 系统自身其余属性 */
    private List<VpkPcfPropertyDTO> properties;
    /** 渲染器 */
    private List<VpkPcfComponentDTO> renderers;
    /** 初始化器 */
    private List<VpkPcfComponentDTO> initializers;
    /** 操作符 */
    private List<VpkPcfComponentDTO> operators;
    /** 发射器 */
    private List<VpkPcfComponentDTO> emitters;
    /** 子粒子系统 */
    private List<VpkPcfComponentDTO> children;
    /** 约束 */
    private List<VpkPcfComponentDTO> constraints;
    /** 力场 */
    private List<VpkPcfComponentDTO> forces;
}