package net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：回收站恢复执行结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 回收站恢复结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpRecycleRestoreResult {

    /** 成功恢复数 */
    private int restored;
    /** 因冲突被跳过数 */
    private int skipped;
    /** 失败数 */
    private int failed;
    /** 逐条消息总数 */
    private int messagesTotal;
    /** 逐条消息是否被截断（最多返回 100 条） */
    private boolean messagesTruncated;
    /** 逐条消息 */
    @Builder.Default
    private List<String> messages = new ArrayList<>();
}