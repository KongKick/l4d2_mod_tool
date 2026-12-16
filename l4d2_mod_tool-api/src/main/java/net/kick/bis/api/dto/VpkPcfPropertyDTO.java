package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 嵌套响应 DTO。
 * 职责：PCF 属性键值对的展示结构。
 * 使用方：VpkPcfSystemDTO、VpkPcfComponentDTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** PCF 属性键值对 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkPcfPropertyDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 属性名 */
    private String name;
    /** 格式化后的值文本 */
    private String value;
}