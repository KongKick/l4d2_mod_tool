package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：.phy 文件中单个碰撞体的参数。
 * 使用方：VpkPhyInfoDTO.solids。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 物理碰撞体 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkPhySolidDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 碰撞体下标 */
    private Integer index;
    /** 碰撞体名称 */
    private String name;
    /** 碰撞体记录的数据长度（字节） */
    private Integer dataLength;
    /** 质量；文件未写时为 null */
    private Double mass;
    /** 表面材质类型，如 sword、flesh、default */
    private String surfaceProp;
    /** 线性阻尼；文件未写时为 null */
    private Double damping;
    /** 旋转阻尼；文件未写时为 null */
    private Double rotDamping;
    /** 惯性系数；文件未写时为 null */
    private Double inertia;
    /** 体积；文件未写时为 null */
    private Double volume;
}
