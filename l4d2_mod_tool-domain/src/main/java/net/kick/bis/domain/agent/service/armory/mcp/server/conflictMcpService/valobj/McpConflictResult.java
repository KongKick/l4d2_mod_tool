package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— checkConflicts 工具返回值。
 * 职责：冲突检测结果的精简视图，避免把成百上千组冲突一次性灌给模型。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * 冲突检测结果（AI 工具返回值）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpConflictResult {

    /** 冲突组总数 */
    private int totalConflicts;

    /** 参与扫描的 VPK 数量 */
    private int scannedVpks;

    /** conflictGroups 是否被截断（超过 20 组时只返回前 20 组） */
    private boolean groupsTruncated;

    /** 冲突明细分组，按严重程度排序，最多前 20 组 */
    private List<McpConflictGroup> conflictGroups;
}