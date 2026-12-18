package net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个模型 LOD0 面数摘要（用于找出最吃性能的模型）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单个模型的面数统计。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModelStat {

    /** .mdl 在 VPK 内的路径 */
    private String path;

    /** LOD0 顶点数 */
    private int vertices;

    /** LOD0 三角面数 */
    private int triangles;

    /** 解析提示；成功时为 null */
    private String message;
}