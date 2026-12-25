package net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— applyMyWorkflow 工具返回值。
 * 职责：把编排校验/应用结果以精简 JSON 返回给 AI，便于它向用户解释“是否已生效、何时生效”。
 */

import lombok.Data;

/**
 * 工作流编排应用结果（AI 工具返回值）。
 */
@Data
public class McpWorkflowApplyResult {

    private String agentId;
    private String source;
    /** true 表示仅校验预览，未保存 */
    private boolean dryRun;
    /** true 表示已落库并替换运行实例 */
    private boolean applied;
    private Integer previousRevision;
    /** 应用后的版本号；dryRun 时等于 previousRevision */
    private Integer revision;
    private String entry;
    private int agentCount;
    private int workflowCount;
    private boolean workflowOverridden;
    private String message;
}