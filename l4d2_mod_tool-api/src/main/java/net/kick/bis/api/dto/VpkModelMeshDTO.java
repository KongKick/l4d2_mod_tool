package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：模型网格在网格二进制数据中的位置与统计。
 * 使用方：VpkModelPartDTO.meshes；前端据此从 /model/mesh 的二进制里切出各网格。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 模型网格 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkModelMeshDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 所属 Body 部件下标 */
    private Integer bodypartIndex;
    /** 所属模型变体下标 */
    private Integer modelIndex;
    /** 网格下标 */
    private Integer meshIndex;
    /** 使用的材质下标（对应 materials 列表） */
    private Integer materialIndex;
    /** 使用的材质名称 */
    private String materialName;
    /** 网格第一个顶点在二进制顶点数据中的下标 */
    private Integer vertexOffset;
    /** 网格顶点数 */
    private Integer vertexCount;
    /** 网格第一个索引在二进制索引数据中的下标 */
    private Integer indexOffset;
    /** 索引数量（三角形数 × 3） */
    private Integer indexCount;
    /** 三角形数 */
    private Integer triangleCount;
}
