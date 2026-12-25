package net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— getMyWorkflow 工具返回值。
 * 职责：向 AI 展示“自身编排”的脱敏快照：不包含系统提示词明文、API Key 等敏感内容。
 */

import lombok.Data;

import java.util.List;

/**
 * 当前智能体工作流编排快照（AI 工具返回值）。
 */
@Data
public class McpWorkflowSnapshot {

    /** 当前智能体 ID */
    private String agentId;

    /** 智能体展示名称 */
    private String agentName;

    /** 配置来源：YAML 或 CUSTOM */
    private String source;

    /** 当前配置版本号：调用 applyMyWorkflow 时应作为 expectedRevision 回传 */
    private Integer revision;

    /** 是否启用 */
    private boolean enabled;

    /** 运行态：READY / FAILED / UNLOADED */
    private String runtimeStatus;

    /** 是否已覆盖 YAML 工作流编排 */
    private boolean workflowOverridden;

    /** 当前入口节点（runner.agentName） */
    private String entry;

    /** 子智能体摘要（不含 instruction 提示词明文） */
    private List<AgentSummary> agents;

    /** 工作流列表 */
    private List<WorkflowSummary> workflows;

    /**
     * 子智能体摘要。
     */
    @Data
    public static class AgentSummary {
        private String name;
        private String description;
        private String outputKey;
        /** 是否存在系统提示词（不回传明文，避免提示词泄漏到对话与日志） */
        private boolean hasInstruction;
    }

    /**
     * 工作流摘要。
     */
    @Data
    public static class WorkflowSummary {
        private String type;
        private String name;
        private String description;
        private Integer maxIterations;
        private List<String> subAgents;
    }
}