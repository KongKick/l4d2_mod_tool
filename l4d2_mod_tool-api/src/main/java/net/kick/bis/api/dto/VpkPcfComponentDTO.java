package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 嵌套响应 DTO。
 * 职责：PCF 粒子组件（渲染器 / 初始化器 / 操作符 / 发射器 / 子粒子等）的结构。
 * 使用方：VpkPcfSystemDTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** PCF 粒子组件 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkPcfComponentDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 组件元素名 */
    private String name;
    /** 元素类型 */
    private String type;
    /** 函数名 */
    private String functionName;
    /** 其余属性 */
    private List<VpkPcfPropertyDTO> properties;
}