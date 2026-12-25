package net.kick.bis.test.agent;

/*
 * 文件职责：WorkflowMcpService 本地工具单元测试。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、Spring AI MethodToolCallbackProvider。
 * 覆盖点：上下文 agentId 校验、脱敏快照不泄漏提示词、方案映射与 dryRun 透传、工具 Schema 可生成且包含核心字段。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowApplyResult;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowPlan;
import net.kick.bis.domain.agent.service.IAiAgentConfigService;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.WorkflowMcpService;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowApplyResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowPlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowSnapshot;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupContextKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工作流编排工具测试。
 */
class WorkflowMcpServiceTest {

    private static final String AGENT_ID = "100002";

    private WorkflowMcpService service;
    private IAiAgentConfigService configService;
    private ToolContext toolContext;

    @BeforeEach
    void setUp() {
        configService = mock(IAiAgentConfigService.class);
        service = new WorkflowMcpService(configService);
        toolContext = new ToolContext(Map.of(ToolBackupContextKeys.TOOL_CONTEXT_AGENT_ID, AGENT_ID));
    }

    @Test
    void getMyWorkflowReturnsSanitizedSnapshotForCurrentAgent() {
        AiAgentConfigRecord record = AiAgentConfigRecord.builder()
                .revision(7)
                .workflowOverridden(true)
                .config(sampleConfig())
                .build();
        when(configService.getConfig(AGENT_ID)).thenReturn(record);
        when(configService.isYamlConfigured(AGENT_ID)).thenReturn(true);
        when(configService.getRuntime(AGENT_ID)).thenReturn(null);

        McpWorkflowSnapshot snapshot = service.getMyWorkflow(toolContext);

        assertEquals(AGENT_ID, snapshot.getAgentId());
        assertEquals("YAML", snapshot.getSource());
        assertEquals(7, snapshot.getRevision());
        assertTrue(snapshot.isWorkflowOverridden());
        assertEquals("UNLOADED", snapshot.getRuntimeStatus());
        assertEquals("MainFlow", snapshot.getEntry());
        assertEquals(2, snapshot.getAgents().size());
        assertTrue(snapshot.getAgents().get(0).isHasInstruction());
        assertEquals("隐藏提示词不能出现在快照里", snapshot.getAgents().get(0).getDescription());
        assertEquals(1, snapshot.getWorkflows().size());
        assertEquals(List.of("PlanAgent", "WriteAgent"), snapshot.getWorkflows().get(0).getSubAgents());
        // DTO 明确没有 instruction 字段，避免系统提示词经由工具结果进入对话
        assertFalse(java.util.Arrays.stream(McpWorkflowSnapshot.AgentSummary.class.getDeclaredFields())
                .anyMatch(field -> field.getName().equals("instruction")));
    }

    @Test
    void missingAgentContextRejected() {
        ToolContext empty = new ToolContext(Map.of());
        assertThrows(IllegalStateException.class, () -> service.getMyWorkflow(empty));
        assertThrows(IllegalStateException.class, () -> service.getMyWorkflow(null));
    }

    @Test
    void applyMyWorkflowMapsPlanAndDryRunToDomainService() {
        McpWorkflowPlan plan = new McpWorkflowPlan();
        McpWorkflowPlan.AgentSpec agent = new McpWorkflowPlan.AgentSpec();
        agent.setName("PlanAgent");
        agent.setInstruction("规划提示词");
        McpWorkflowPlan.WorkflowSpec workflow = new McpWorkflowPlan.WorkflowSpec();
        workflow.setType("loop");
        workflow.setName("ReviewLoop");
        workflow.setMaxIterations(4);
        workflow.setSubAgents(List.of("PlanAgent"));
        plan.setAgents(List.of(agent));
        plan.setWorkflows(List.of(workflow));
        plan.setEntry("ReviewLoop");
        plan.setExpectedRevision(7);

        when(configService.applyWorkflowPlan(eq(AGENT_ID), any())).thenReturn(AiAgentWorkflowApplyResult.builder()
                .agentId(AGENT_ID)
                .source("YAML")
                .dryRun(true)
                .applied(false)
                .previousRevision(7)
                .revision(7)
                .entry("ReviewLoop")
                .agentCount(1)
                .workflowCount(1)
                .workflowOverridden(true)
                .message("preview ok")
                .build());

        McpWorkflowApplyResult result = service.applyMyWorkflow(plan, true, toolContext);

        ArgumentCaptor<AiAgentWorkflowPlan> captor = ArgumentCaptor.forClass(AiAgentWorkflowPlan.class);
        verify(configService).applyWorkflowPlan(eq(AGENT_ID), captor.capture());
        AiAgentWorkflowPlan command = captor.getValue();
        assertTrue(command.isDryRun());
        assertEquals(7, command.getExpectedRevision());
        assertEquals("ReviewLoop", command.getEntry());
        assertEquals("规划提示词", command.getAgents().get(0).getInstruction());
        assertEquals("loop", command.getWorkflows().get(0).getType());
        assertEquals(4, command.getWorkflows().get(0).getMaxIterations());
        assertTrue(result.isDryRun());
        assertFalse(result.isApplied());
        assertEquals("preview ok", result.getMessage());
    }

    @Test
    void applyMyWorkflowCallbackBindsNestedJsonAndToolContext() {
        when(configService.applyWorkflowPlan(eq(AGENT_ID), any())).thenReturn(AiAgentWorkflowApplyResult.builder()
                .agentId(AGENT_ID)
                .source("YAML")
                .dryRun(true)
                .applied(false)
                .previousRevision(7)
                .revision(7)
                .entry("LoopFlow")
                .agentCount(1)
                .workflowCount(1)
                .message("preview ok")
                .build());
        ToolCallback callback = callbackNamed("applyMyWorkflow");
        String input = """
                {"plan":{"agents":[{"name":"A","instruction":"提示词","outputKey":"out"}],\
                "workflows":[{"type":"loop","name":"LoopFlow","maxIterations":2,"subAgents":["A"]}],\
                "entry":"LoopFlow","expectedRevision":7},"dryRun":true}
                """;

        String output = callback.call(input, toolContext);

        ArgumentCaptor<AiAgentWorkflowPlan> captor = ArgumentCaptor.forClass(AiAgentWorkflowPlan.class);
        verify(configService).applyWorkflowPlan(eq(AGENT_ID), captor.capture());
        assertTrue(captor.getValue().isDryRun());
        assertEquals(7, captor.getValue().getExpectedRevision());
        assertEquals("提示词", captor.getValue().getAgents().get(0).getInstruction());
        assertEquals("loop", captor.getValue().getWorkflows().get(0).getType());
        assertEquals(List.of("A"), captor.getValue().getWorkflows().get(0).getSubAgents());
        assertTrue(output.contains("preview ok"), output);
    }

    @Test
    void toolSchemaExposesNestedWorkflowPlanFields() {
        assertNotNull(callbackNamed("getMyWorkflow"));
        ToolCallback apply = callbackNamed("applyMyWorkflow");
        String schema = apply.getToolDefinition().inputSchema();
        assertNotNull(schema);
        assertTrue(schema.contains("agents"), "Schema 应包含 agents: " + schema);
        assertTrue(schema.contains("workflows"), "Schema 应包含 workflows: " + schema);
        assertTrue(schema.contains("subAgents"), "Schema 应包含 subAgents: " + schema);
        assertTrue(schema.contains("dryRun"), "Schema 应包含 dryRun: " + schema);
        assertFalse(schema.contains("toolContext"), "ToolContext 不应出现在入参 Schema: " + schema);
    }

    private ToolCallback callbackNamed(String name) {
        ToolCallback[] callbacks = MethodToolCallbackProvider.builder()
                .toolObjects(service)
                .build()
                .getToolCallbacks();
        for (ToolCallback callback : callbacks) {
            if (name.equals(callback.getToolDefinition().name())) {
                return callback;
            }
        }
        throw new AssertionError("未找到工具回调：" + name);
    }

    private static AiAgentConfigTableVO sampleConfig() {
        AiAgentConfigTableVO config = new AiAgentConfigTableVO();
        config.setIsEnabled(true);
        AiAgentConfigTableVO.Agent main = new AiAgentConfigTableVO.Agent();
        main.setAgentId(AGENT_ID);
        main.setAgentName("游戏助手");
        config.setAgent(main);

        AiAgentConfigTableVO.Module module = new AiAgentConfigTableVO.Module();
        AiAgentConfigTableVO.Module.Agent plan = new AiAgentConfigTableVO.Module.Agent();
        plan.setName("PlanAgent");
        plan.setInstruction("绝对不可泄漏的系统提示词");
        plan.setDescription("隐藏提示词不能出现在快照里");
        plan.setOutputKey("plan");
        AiAgentConfigTableVO.Module.Agent write = new AiAgentConfigTableVO.Module.Agent();
        write.setName("WriteAgent");
        write.setInstruction("写提示词");
        module.setAgents(List.of(plan, write));

        AiAgentConfigTableVO.Module.AgentWorkflow workflow = new AiAgentConfigTableVO.Module.AgentWorkflow();
        workflow.setType("sequential");
        workflow.setName("MainFlow");
        workflow.setMaxIterations(3);
        workflow.setSubAgents(List.of("PlanAgent", "WriteAgent"));
        module.setAgentWorkflows(List.of(workflow));
        AiAgentConfigTableVO.Module.Runner runner = new AiAgentConfigTableVO.Module.Runner();
        runner.setAgentName("MainFlow");
        module.setRunner(runner);
        config.setModule(module);
        return config;
    }
}