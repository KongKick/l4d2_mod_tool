package net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把“AI 给自身编排工作流”包装成两个 @Tool 方法：
 *   1. getMyWorkflow：读取当前智能体自身的子智能体/工作流/入口/版本号（脱敏，不含提示词明文）；
 *   2. applyMyWorkflow：校验并保存完整的子智能体 + 工作流 + 入口编排，热替换运行实例，下一轮对话生效。
 * 挂载：在智能体配置的 chat-model.tool-mcp-list 中按 Bean 名 workflowMcpService 挂载。
 * 上下文：通过 ToolContext.aiChatAgentId 定位“当前调用工具的智能体”，只能修改自身，不能跨智能体改配置。
 * 安全：复校验 → 装配成功后才落库/替换运行实例；支持 dryRun 预览；对规模、名称与循环步数做上限防护。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowApplyResult;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowPlan;
import net.kick.bis.domain.agent.service.IAiAgentConfigService;
import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.converter.WorkflowMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowApplyResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowPlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowSnapshot;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupContextKeys;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * AI 自主工作流编排本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "工作流编排", summary = "让 AI 查询自身编排，并用 Sequential / Parallel / Loop 组合子智能体热更新自己的工作流")
@Service
@RequiredArgsConstructor
public class WorkflowMcpService {

    private final IAiAgentConfigService aiAgentConfigService;

    /**
     * 查询当前智能体自身的工作流编排快照。
     *
     * @param toolContext Spring AI 工具上下文（由 SimSpringAI 注入 aiChatAgentId）
     * @return 脱敏编排快照（含 revision 供后续乐观锁使用）
     */
    @Tool(name = "getMyWorkflow",
            description = "查询当前智能体自身的编排配置：子智能体摘要（名称/描述/outputKey，不含系统提示词）、"
                    + "工作流列表（sequential/parallel/loop 及 subAgents）、当前入口 entry、配置版本号 revision。"
                    + "当用户要求查看/调整你的工作流、拆分多个子智能体协作、或需要知道自身编排结构时先调用本工具；"
                    + "修改前务必先调用，保存时把返回的 revision 作为 expectedRevision 回传。")
    public McpWorkflowSnapshot getMyWorkflow(ToolContext toolContext) {
        String agentId = requireCurrentAgentId(toolContext);
        AiAgentConfigRecord record = aiAgentConfigService.getConfig(agentId);
        if (record == null || record.getConfig() == null) {
            throw new IllegalStateException("智能体配置不存在：" + agentId);
        }
        McpWorkflowSnapshot snapshot = WorkflowMcpConverter.toSnapshot(
                agentId, record, aiAgentConfigService.isYamlConfigured(agentId),
                aiAgentConfigService.getRuntime(agentId));
        log.info("[Tool] getMyWorkflow agentId={}, revision={}, agents={}, workflows={}",
                agentId, snapshot.getRevision(),
                snapshot.getAgents() == null ? 0 : snapshot.getAgents().size(),
                snapshot.getWorkflows() == null ? 0 : snapshot.getWorkflows().size());
        return snapshot;
    }

    /**
     * 校验并应用当前智能体自身的完整工作流编排。
     *
     * @param plan        完整编排方案（agents / workflows 为覆盖式全量列表）
     * @param dryRun      可选：true 只校验与装配预览，不保存也不生效；默认 false
     * @param toolContext Spring AI 工具上下文（由 SimSpringAI 注入 aiChatAgentId）
     * @return 编排结果（版本号、入口、是否已生效）
     */
    @Tool(name = "applyMyWorkflow",
            description = "为你自己保存并热更新完整的工作流编排（覆盖式：agents 与 workflows 要传全量列表，没列出的旧节点会被移除）。"
                    + "只修改子智能体、工作流与入口，不影响模型接入、MCP 工具、技能和智能体展示信息。"
                    + "编排规则：agents 至少一个；workflows 按声明顺序构建，工作流 type 支持 sequential（按 subAgents 顺序串行）、"
                    + "parallel（所有子节点并行）、loop（按 subAgents 循环，最多 maxIterations 次，1~20，默认 3）；"
                    + "每个工作流的 subAgents 只能引用已声明的子智能体或排在前面的工作流（可嵌套，天然禁止循环引用）；"
                    + "子智能体/outputKey 可从 getMyWorkflow 获取，同名子智能体省略 instruction/description/outputKey 表示沿用原值，新增子智能体必须提供 instruction。"
                    + "建议先用 dryRun=true 校验预览，通过后再传 dryRun=false 应用；成功后新运行实例在下一轮对话生效（当前轮继续使用旧实例）。"
                    + "只有用户明确要求创建/修改工作流或子智能体时才调用；不确定现有结构时先调用 getMyWorkflow。")
    public McpWorkflowApplyResult applyMyWorkflow(
            McpWorkflowPlan plan,
            @ToolParam(required = false,
                    description = "true 表示只校验并装配预览、不落库不生效；false 或省略表示真正保存并热更新")
            Boolean dryRun,
            ToolContext toolContext) {
        String agentId = requireCurrentAgentId(toolContext);
        boolean preview = Boolean.TRUE.equals(dryRun);
        AiAgentWorkflowPlan command = WorkflowMcpConverter.toPlan(plan, preview);
        AiAgentWorkflowApplyResult result = aiAgentConfigService.applyWorkflowPlan(agentId, command);
        log.info("[Tool] applyMyWorkflow agentId={}, dryRun={}, applied={}, revision={}, entry={}, agents={}, workflows={}",
                agentId, result.isDryRun(), result.isApplied(), result.getRevision(), result.getEntry(),
                result.getAgentCount(), result.getWorkflowCount());
        return WorkflowMcpConverter.toApplyResult(result);
    }

    /** 从 ToolContext 读取当前智能体 ID；缺失时拒绝执行，避免误改其它智能体 */
    private static String requireCurrentAgentId(ToolContext toolContext) {
        Map<String, Object> context = toolContext == null ? null : toolContext.getContext();
        Object value = context == null ? null : context.get(ToolBackupContextKeys.TOOL_CONTEXT_AGENT_ID);
        String agentId = value == null ? null : StringUtils.trimToNull(String.valueOf(value));
        if (agentId == null) {
            throw new IllegalStateException("缺少当前智能体上下文（aiChatAgentId），无法访问自身工作流编排");
        }
        return agentId;
    }
}