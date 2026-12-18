package net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：全部 Mod 模型统计的精简视图：只返回面数最高的前 30 个 Mod，每个 Mod 附带前 5 个模型。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型面数统计汇总。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModelStatsResult {

    /** 参与统计的 Mod 总数 */
    private int totalMods;

    /** 解析成功的模型总数 */
    private int totalModels;

    /** 顶点总数 */
    private long totalVertices;

    /** 三角面总数 */
    private long totalTriangles;

    /** 扫描耗时，毫秒 */
    private long durationMs;

    /** items 中返回的 Mod 数（按三角面降序，最多 30 个） */
    private int itemsReturned;

    /** 明细是否被截断（Mod 总数 > 返回数） */
    private boolean itemsTruncated;

    /** 各 Mod 明细（按三角面总数降序） */
    @Builder.Default
    private List<McpModModelStats> items = new ArrayList<>();
}