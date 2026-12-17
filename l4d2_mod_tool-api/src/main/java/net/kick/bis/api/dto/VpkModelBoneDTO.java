package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：模型骨骼（绑定姿势下的世界坐标）。
 * 使用方：VpkModelPreviewDTO.bones。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 模型骨骼 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkModelBoneDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 骨骼下标 */
    private Integer index;
    /** 骨骼名称 */
    private String name;
    /** 父骨骼下标；根骨骼为 -1 */
    private Integer parent;
    /** 绑定姿势下的世界坐标 X */
    private Float x;
    /** 绑定姿势下的世界坐标 Y */
    private Float y;
    /** 绑定姿势下的世界坐标 Z */
    private Float z;
}
