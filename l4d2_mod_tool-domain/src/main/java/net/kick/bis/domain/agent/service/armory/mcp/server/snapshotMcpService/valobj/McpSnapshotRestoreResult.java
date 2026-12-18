package net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：快照恢复执行结果视图（消息最多 100 条）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 快照恢复结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpSnapshotRestoreResult {

    /** 目标快照 ID */
    private String snapshotId;
    /** 实际启用文件数 */
    private int enabled;
    /** 实际禁用文件数 */
    private int disabled;
    /** 实际还原文件内容数 */
    private int restored;
    /** 缺失未恢复数 */
    private int missing;
    /** 逐条消息总数 */
    private int messagesTotal;
    /** 消息是否截断（最多 100 条） */
    private boolean messagesTruncated;
    /** 逐条消息 */
    @Builder.Default
    private List<String> messages = new ArrayList<>();
}