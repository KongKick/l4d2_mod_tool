package net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：智能体配置记录/运行态 ↔ 工作流编排工具 DTO；工具入参 → 领域编排命令。
 * 注意：快照只保留编排摘要，绝不包含 instruction 提示词明文与 apiKey。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowApplyResult;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowPlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowApplyResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowPlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * 工作流编排工具转换器。
 */
public final class WorkflowMcpConverter {

    private WorkflowMcpConverter() {
    }

    /**
     * 构建当前智能体编排脱敏快照。
     *
     * @param agentId        当前智能体 ID
     * @param record         配置记录（可含密钥，转换时只取编排相关字段）
     * @param yamlConfigured 是否 YAML 来源
     * @param runtime        当前运行态，可为 null
     * @return 工具快照
     */
    public static McpWorkflowSnapshot toSnapshot(String agentId, AiAgentConfigRecord record,
                                                 boolean yamlConfigured, AiAgentRuntime runtime) {
        McpWorkflowSnapshot snapshot = new McpWorkflowSnapshot();
        snapshot.setAgentId(agentId);
        snapshot.setSource(yamlConfigured ? "YAML" : "CUSTOM");
        if (record == null || record.getConfig() == null) {
            return snapshot;
        }
        AiAgentConfigTableVO config = record.getConfig();
        snapshot.setRevision(record.getRevision());
        snapshot.setEnabled(Boolean.TRUE.equals(config.getIsEnabled()));
        snapshot.setWorkflowOverridden(Boolean.TRUE.equals(record.getWorkflowOverridden()));
        if (runtime == null) {
            snapshot.setRuntimeStatus("UNLOADED");
        } else if (runtime.getStatus() != null) {
            snapshot.setRuntimeStatus(runtime.getStatus().name());
        }
        if (config.getAgent() != null) {
            snapshot.setAgentName(config.getAgent().getAgentName());
        }
        AiAgentConfigTableVO.Module module = config.getModule();
        if (module == null) {
            return snapshot;
        }
        snapshot.setEntry(module.getRunner() == null ? null : module.getRunner().getAgentName());
        List<AiAgentConfigTableVO.Module.Agent> agents = module.getAgents();
        if (agents != null) {
            List<McpWorkflowSnapshot.AgentSummary> summaries = new ArrayList<>(agents.size());
            for (AiAgentConfigTableVO.Module.Agent agent : agents) {
                if (agent == null) {
                    continue;
                }
                McpWorkflowSnapshot.AgentSummary summary = new McpWorkflowSnapshot.AgentSummary();
                summary.setName(agent.getName());
                summary.setDescription(agent.getDescription());
                summary.setOutputKey(agent.getOutputKey());
                summary.setHasInstruction(agent.getInstruction() != null && !agent.getInstruction().isBlank());
                summaries.add(summary);
            }
            snapshot.setAgents(summaries);
        }
        List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows = module.getAgentWorkflows();
        if (workflows != null) {
            List<McpWorkflowSnapshot.WorkflowSummary> summaries = new ArrayList<>(workflows.size());
            for (AiAgentConfigTableVO.Module.AgentWorkflow workflow : workflows) {
                if (workflow == null) {
                    continue;
                }
                McpWorkflowSnapshot.WorkflowSummary summary = new McpWorkflowSnapshot.WorkflowSummary();
                summary.setType(workflow.getType());
                summary.setName(workflow.getName());
                summary.setDescription(workflow.getDescription());
                summary.setMaxIterations(workflow.getMaxIterations());
                summary.setSubAgents(workflow.getSubAgents() == null ? null : new ArrayList<>(workflow.getSubAgents()));
                summaries.add(summary);
            }
            snapshot.setWorkflows(summaries);
        }
        return snapshot;
    }

    /**
     * 工具编排方案 → 领域命令。
     *
     * @param source 工具入参方案
     * @param dryRun 是否仅校验预览
     * @return 领域编排命令
     */
    public static AiAgentWorkflowPlan toPlan(McpWorkflowPlan source, boolean dryRun) {
        if (source == null) {
            throw new IllegalArgumentException("工作流编排方案不能为空");
        }
        List<AiAgentConfigTableVO.Module.Agent> agents = null;
        if (source.getAgents() != null) {
            agents = new ArrayList<>(source.getAgents().size());
            for (McpWorkflowPlan.AgentSpec spec : source.getAgents()) {
                if (spec == null) {
                    agents.add(null);
                    continue;
                }
                AiAgentConfigTableVO.Module.Agent agent = new AiAgentConfigTableVO.Module.Agent();
                agent.setName(spec.getName());
                agent.setDescription(spec.getDescription());
                agent.setInstruction(spec.getInstruction());
                agent.setOutputKey(spec.getOutputKey());
                agents.add(agent);
            }
        }
        List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows = null;
        if (source.getWorkflows() != null) {
            workflows = new ArrayList<>(source.getWorkflows().size());
            for (McpWorkflowPlan.WorkflowSpec spec : source.getWorkflows()) {
                if (spec == null) {
                    workflows.add(null);
                    continue;
                }
                AiAgentConfigTableVO.Module.AgentWorkflow workflow = new AiAgentConfigTableVO.Module.AgentWorkflow();
                workflow.setType(spec.getType());
                workflow.setName(spec.getName());
                workflow.setDescription(spec.getDescription());
                workflow.setMaxIterations(spec.getMaxIterations());
                workflow.setSubAgents(spec.getSubAgents() == null ? null : new ArrayList<>(spec.getSubAgents()));
                workflows.add(workflow);
            }
        }
        return AiAgentWorkflowPlan.builder()
                .agents(agents)
                .workflows(workflows)
                .entry(source.getEntry())
                .expectedRevision(source.getExpectedRevision())
                .dryRun(dryRun)
                .build();
    }

    /**
     * 领域编排结果 → 工具返回值。
     *
     * @param source 领域结果
     * @return 工具结果
     */
    public static McpWorkflowApplyResult toApplyResult(AiAgentWorkflowApplyResult source) {
        McpWorkflowApplyResult result = new McpWorkflowApplyResult();
        if (source == null) {
            return result;
        }
        result.setAgentId(source.getAgentId());
        result.setSource(source.getSource());
        result.setDryRun(source.isDryRun());
        result.setApplied(source.isApplied());
        result.setPreviousRevision(source.getPreviousRevision());
        result.setRevision(source.getRevision());
        result.setEntry(source.getEntry());
        result.setAgentCount(source.getAgentCount());
        result.setWorkflowCount(source.getWorkflowCount());
        result.setWorkflowOverridden(source.isWorkflowOverridden());
        result.setMessage(source.getMessage());
        return result;
    }
}