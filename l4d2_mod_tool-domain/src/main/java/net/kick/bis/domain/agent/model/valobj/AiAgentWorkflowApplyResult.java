package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：AI 工作流编排结果对象——返回本次校验/应用后的版本、入口与统计信息。
 * 所属领域：agent。
 * 关键依赖：无（纯 POJO）。
 * 被谁调用：AiAgentConfigServiceImpl.applyWorkflowPlan → WorkflowMcpService 转成工具返回值。
 * 数据来源/去向：内存结果，不落盘；不含提示词与密钥等敏感内容。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 工作流编排结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAgentWorkflowApplyResult {

    /** 智能体 ID */
    private String agentId;

    /** 配置来源：YAML / CUSTOM */
    private String source;

    /** 是否为仅校验的预览调用 */
    private boolean dryRun;

    /** 是否已落库并替换运行态 */
    private boolean applied;

    /** 应用前版本号 */
    private Integer previousRevision;

    /** 应用后的版本号；dryRun 时等于 previousRevision */
    private Integer revision;

    /** 最终入口节点名称 */
    private String entry;

    /** 子智能体数量 */
    private int agentCount;

    /** 工作流数量 */
    private int workflowCount;

    /** 是否已标记工作流覆盖（YAML 智能体由 AI 修改工作流后为 true） */
    private boolean workflowOverridden;

    /** 给 AI / 用户看的结果说明 */
    private String message;
}