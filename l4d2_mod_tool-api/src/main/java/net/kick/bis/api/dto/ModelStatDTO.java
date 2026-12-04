package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应嵌套 DTO。
 * 职责：单个 Source 引擎模型的 LOD0 面数统计，作为 ModModelStatsDTO#models 的元素。
 * 使用方：trigger 层 ModelStatsController#scan（由 ModelStatsService 解析 VPK 内的 .mdl/.vvd/.vtx）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 单个 Source 模型（.mdl + .vvd + .dx90.vtx）的 LOD0 面数
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModelStatDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** .mdl 在 VPK 内的路径（models/...），作为模型标识 */
    private String path;
    /** 对应的 .vvd 路径（顶点数据）；缺失时为 null 且解析失败 */
    private String vvdPath;
    /** 对应的 .dx90.vtx 路径（索引数据）；缺失时为 null 且解析失败 */
    private String vtxPath;
    /** LOD0 顶点数，单位：个 */
    private int vertices;
    /** LOD0 三角面数，单位：个（= 索引数 / 3） */
    private int triangles;
    /** 单模型解析提示（如“缺少 .vvd”），成功时为 null */
    private String message;
}
