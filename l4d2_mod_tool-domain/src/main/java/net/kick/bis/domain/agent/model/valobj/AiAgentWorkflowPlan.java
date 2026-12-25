package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：AI 工作流编排命令对象——承载“替换子智能体 + 工作流 + 入口”的完整编排方案。
 * 所属领域：agent。
 * 关键依赖：AiAgentConfigTableVO.Module.Agent、AiAgentConfigTableVO.Module.AgentWorkflow。
 * 被谁调用：WorkflowMcpService（注入 AI 工具调用结果）→ AiAgentConfigService.applyWorkflowPlan。
 * 数据来源/去向：纯内存入参，不落盘；校验装配通过后由配置服务合并进智能体配置。
 * 结构说明：agents / workflows 为全量覆盖语义；entry 为空时由服务端保留旧入口或选取默认入口。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * AI 自主编排工作流的领域命令。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAgentWorkflowPlan {

    /** 全量子智能体配置；同名子智能体可省略 instruction 表示沿用原提示词 */
    private List<AiAgentConfigTableVO.Module.Agent> agents;

    /** 全量工作流配置；为空表示单智能体模式 */
    private List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows;

    /** 入口节点（runner.agentName），可空 */
    private String entry;

    /** 读取到的配置版本号，用于乐观锁防并发覆盖，可空 */
    private Integer expectedRevision;

    /** true 表示只做校验与装配预览，不落库、不替换运行态 */
    private boolean dryRun;
}