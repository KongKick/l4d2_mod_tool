package net.kick.bis.domain.agent.service.armory.mcp.server.problemScanMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：问题 Mod 二分查找会话的精简视图：状态、轮次、当前候选/临时禁用名单（截断）、可疑 Mod 与提示信息。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 问题 Mod 查找会话摘要。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpProblemScanSession {

    /** 状态：none / active / found / restored */
    private String status;

    /** 状态中文描述：未开始 / 进行中 / 已定位 / 已恢复 */
    private String statusDesc;

    /** 是否进行中 */
    private boolean active;

    /** 是否已定位可疑 Mod */
    private boolean found;

    /** 当前二分轮次；未开始为 0 */
    private int round;

    /** 会话绑定的 addons 根目录绝对路径；未开始为 null */
    private String rootDir;

    /** 会话开始时间（ISO-8601） */
    private String startedAt;

    /** 最近状态变更时间（ISO-8601） */
    private String updatedAt;

    /** 面向用户的提示信息；无提示为 null */
    private String message;

    /** 定位到的可疑 Mod；仅 status=found 时非空 */
    private McpProblemScanItem suspiciousMod;

    /** 会话开始时的启用 Mod 总数 */
    private int originalCount;

    /** 当前候选 Mod 数 */
    private int candidateCount;

    /** 当前候选 Mod 文件名列表（最多 60 个） */
    @Builder.Default
    private List<String> candidateNames = new ArrayList<>();

    /** 候选名单是否被截断 */
    private boolean candidateNamesTruncated;

    /** 本轮被临时禁用的 Mod 数（实际已移入 disabled） */
    private int disabledCount;

    /** 本轮被临时禁用的 Mod 文件名列表（最多 60 个） */
    @Builder.Default
    private List<String> disabledNames = new ArrayList<>();

    /** 临时禁用名单是否被截断 */
    private boolean disabledNamesTruncated;
}