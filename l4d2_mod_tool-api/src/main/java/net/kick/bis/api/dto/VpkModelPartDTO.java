package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：模型的部件（Body 部件下的一个模型变体）及其网格。
 * 使用方：VpkModelPreviewDTO.parts。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** 模型部件 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkModelPartDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Body 部件下标 */
    private Integer bodypartIndex;
    /** Body 部件名称 */
    private String bodypartName;
    /** 该 Body 部件下的模型变体下标 */
    private Integer modelIndex;
    /** 模型变体名称 */
    private String modelName;
    /** 该部件的顶点总数 */
    private Integer vertexCount;
    /** 该部件的三角形总数 */
    private Integer triangleCount;
    /** 该部件的网格列表 */
    private List<VpkModelMeshDTO> meshes;
}
