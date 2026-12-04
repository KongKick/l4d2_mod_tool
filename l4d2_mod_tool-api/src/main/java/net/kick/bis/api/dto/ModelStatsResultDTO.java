package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“模型面数检测”接口的整体汇总，对应 GET /api/v1/tools/model-stats/scan 的 Response.data。
 * 使用方：trigger 层 ModelStatsController#scan（由 domain.mod.service.ModelStatsService#scan 返回）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 模型面数统计的汇总结果，包含整体合计与各 Mod 明细。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModelStatsResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 参与统计的 Mod 数（.vpk 文件数），单位：个 */
    private int totalMods;
    /** 解析成功的模型数（.mdl 数），单位：个；仅统计 LOD0 */
    private int totalModels;
    /** 顶点总数，单位：个；为各 ModModelStatsDTO#totalVertices 之和 */
    private long totalVertices;
    /** 三角面总数，单位：个；为各 ModModelStatsDTO#totalTriangles 之和 */
    private long totalTriangles;
    /** 扫描耗时，单位：毫秒 */
    private long durationMs;
    /** 各 Mod 的明细列表，元素为 ModModelStatsDTO；解析失败的 Mod 也会出现在列表并带 message */
    private List<ModModelStatsDTO> items;
}
