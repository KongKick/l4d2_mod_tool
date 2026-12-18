package net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个 Mod 的模型面数汇总（附带面数最高的前 5 个模型）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 单个 Mod 的模型统计。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModModelStats {

    /** VPK 文件名 */
    private String fileName;

    /** Mod 标题 */
    private String title;

    /** 所在位置：根目录/启用、disabled 目录/禁用、创意工坊 */
    private String location;

    /** 解析成功的模型数 */
    private int modelCount;

    /** 顶点合计 */
    private long totalVertices;

    /** 三角面合计 */
    private long totalTriangles;

    /** 解析提示（如未找到 models 目录、VPK 解析失败）；正常时为 null */
    private String message;

    /** 面数最高的前 5 个模型（按三角面降序） */
    @Builder.Default
    private List<McpModelStat> topModels = new ArrayList<>();
}