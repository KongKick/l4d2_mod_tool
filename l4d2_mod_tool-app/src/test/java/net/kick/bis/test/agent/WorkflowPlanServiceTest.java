package net.kick.bis.test.agent;

/*
 * 文件职责：AiAgentConfigServiceImpl.applyWorkflowPlan 单元测试。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、ReflectionTestUtils、真实 AiAgentConfigValidator（仅 Mock ApplicationContext）。
 * 覆盖点：同名子智能体提示词继承、新增子智能体、工作流/入口更新、乐观锁冲突、dryRun 不落库、
 *        校验失败不污染旧状态、YAML 来源写入 workflowOverridden、隐藏提示词标记继承、规模/名称/步数防护。
 */

import com.google.adk.plugins.BasePlugin;
import net.kick.bis.domain.agent.adapter.repository.IAiAgentConfigRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiModelProviderRepository;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowApplyResult;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowPlan;
import net.kick.bis.domain.agent.service.IArmoryService;
import net.kick.bis.domain.agent.service.config.AiAgentConfigServiceImpl;
import net.kick.bis.domain.agent.service.config.AiAgentConfigValidator;
import net.kick.bis.domain.agent.service.runtime.AgentRuntimeRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AI 工作流编排服务测试。
 */
class WorkflowPlanServiceTest {

    private static final String AGENT_ID = "100004";

    private AiAgentConfigServiceImpl service;
    private IAiAgentConfigRepository configRepository;
    private IArmoryService armoryService;
    private AgentRuntimeRegistry runtimeRegistry;
    private AiAgentConfigRecord existingRecord;

    @BeforeEach
    void setUp() throws Exception {
        service = new AiAgentConfigServiceImpl();
        configRepository = mock(IAiAgentConfigRepository.class);
        armoryService = mock(IArmoryService.class);
        runtimeRegistry = mock(AgentRuntimeRegistry.class);

        ApplicationContext applicationContext = mock(ApplicationContext.class);
        when(applicationContext.containsBean(anyString())).thenReturn(true);
        when(applicationContext.getBeanNamesForType(BasePlugin.class)).thenReturn(new String[0]);
        AiAgentConfigValidator validator = new AiAgentConfigValidator();
        ReflectionTestUtils.setField(validator, "applicationContext", applicationContext);

        ReflectionTestUtils.setField(service, "configRepository", configRepository);
        ReflectionTestUtils.setField(service, "modelProviderRepository", mock(IAiModelProviderRepository.class));
        ReflectionTestUtils.setField(service, "configValidator", validator);
        ReflectionTestUtils.setField(service, "armoryService", armoryService);
        ReflectionTestUtils.setField(service, "runtimeRegistry", runtimeRegistry);

        existingRecord = record(1, configWithExistingAgent(), false);
        when(configRepository.findByAgentId(AGENT_ID)).thenReturn(existingRecord);
        when(armoryService.assembleAgent(any())).thenReturn(AiAgentRegisterVO.builder().agentId(AGENT_ID).build());
    }

    @Test
    void applyMergesExistingInstructionAndAddsNewAgentAndWorkflow() {
        AiAgentWorkflowPlan plan = AiAgentWorkflowPlan.builder()
                .agents(List.of(
                        agent("PlannerAgent", null, null, null),
                        agent("WriterAgent", "你是写手，根据 {plan} 写正文", "负责写正文", "draft")))
                .workflows(List.of(workflow("sequential", "WriteFlow", 3, "PlannerAgent", "WriterAgent")))
                .expectedRevision(1)
                .build();

        AiAgentWorkflowApplyResult result = service.applyWorkflowPlan(AGENT_ID, plan);

        assertTrue(result.isApplied());
        assertFalse(result.isDryRun());
        assertEquals(1, result.getPreviousRevision());
        assertEquals(2, result.getRevision());
        assertEquals("PlannerAgent", result.getEntry());
        assertEquals(2, result.getAgentCount());
        assertEquals(1, result.getWorkflowCount());

        ArgumentCaptor<AiAgentConfigRecord> captor = ArgumentCaptor.forClass(AiAgentConfigRecord.class);
        verify(configRepository).upsert(captor.capture());
        AiAgentConfigRecord saved = captor.getValue();
        assertEquals(2, saved.getRevision());
        assertFalse(Boolean.TRUE.equals(saved.getWorkflowOverridden()));
        AiAgentConfigTableVO.Module module = saved.getConfig().getModule();
        assertEquals(2, module.getAgents().size());
        AiAgentConfigTableVO.Module.Agent planner = module.getAgents().get(0);
        assertEquals("原规划提示词", planner.getInstruction());
        assertEquals("原描述", planner.getDescription());
        assertEquals("plan", planner.getOutputKey());
        AiAgentConfigTableVO.Module.Agent writer = module.getAgents().get(1);
        assertEquals("你是写手，根据 {plan} 写正文", writer.getInstruction());
        assertEquals("draft", writer.getOutputKey());
        assertEquals(Boolean.FALSE, writer.getPromptHidden());
        assertEquals(List.of("PlannerAgent", "WriterAgent"), module.getAgentWorkflows().get(0).getSubAgents());
        verify(runtimeRegistry).put(any());
    }

    @Test
    void yamlAgentSetsWorkflowOverriddenWhenApplied() {
        Set<String> yamlIds = (Set<String>) ReflectionTestUtils.getField(service, "yamlAgentIds");
        assertNotNull(yamlIds);
        yamlIds.add("100002");
        AiAgentConfigRecord yamlRecord = record(3, configWithExistingAgent(), false);
        when(configRepository.findByAgentId("100002")).thenReturn(yamlRecord);

        AiAgentWorkflowApplyResult result = service.applyWorkflowPlan("100002", AiAgentWorkflowPlan.builder()
                .agents(List.of(agent("PlannerAgent", null, null, null)))
                .workflows(List.of())
                .entry("PlannerAgent")
                .expectedRevision(3)
                .build());

        assertTrue(result.isApplied());
        assertTrue(result.isWorkflowOverridden());
        assertEquals("YAML", result.getSource());
        assertTrue(yamlRecord.getWorkflowOverridden());
        assertEquals(4, yamlRecord.getRevision());
        verify(configRepository).upsert(yamlRecord);
    }

    @Test
    void dryRunValidatesAndAssemblesWithoutPersisting() throws Exception {
        AiAgentWorkflowApplyResult result = service.applyWorkflowPlan(AGENT_ID, AiAgentWorkflowPlan.builder()
                .agents(List.of(agent("PlannerAgent", null, null, null)))
                .workflows(List.of())
                .entry("PlannerAgent")
                .expectedRevision(1)
                .dryRun(true)
                .build());

        assertTrue(result.isDryRun());
        assertFalse(result.isApplied());
        assertEquals(1, result.getRevision());
        assertEquals(1, result.getPreviousRevision());
        verify(armoryService).assembleAgent(any());
        verify(configRepository, never()).upsert(any());
        verifyNoInteractions(runtimeRegistry);
    }

    @Test
    void staleRevisionRejectedBeforeValidationOrAssembly() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                service.applyWorkflowPlan(AGENT_ID, AiAgentWorkflowPlan.builder()
                        .agents(List.of(agent("PlannerAgent", null, null, null)))
                        .expectedRevision(0)
                        .build()));

        assertTrue(error.getMessage().contains("配置已被其他操作修改"));
        verifyNoInteractions(armoryService);
        verify(configRepository, never()).upsert(any());
        verifyNoInteractions(runtimeRegistry);
    }

    @Test
    void invalidEntryFailsValidationAndLeavesStoreUntouched() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () ->
                service.applyWorkflowPlan(AGENT_ID, AiAgentWorkflowPlan.builder()
                        .agents(List.of(agent("PlannerAgent", null, null, null)))
                        .entry("NoSuchNode")
                        .build()));

        assertTrue(error.getMessage().contains("入口智能体或工作流不存在"));
        verifyNoInteractions(armoryService);
        verify(configRepository, never()).upsert(any());
        verifyNoInteractions(runtimeRegistry);
    }

    @Test
    void guardrailsRejectTooManyIterationsAndNameCollision() {
        IllegalArgumentException iterations = assertThrows(IllegalArgumentException.class, () ->
                service.applyWorkflowPlan(AGENT_ID, AiAgentWorkflowPlan.builder()
                        .agents(List.of(agent("A", "提示词", "描述", null)))
                        .workflows(List.of(workflow("loop", "LoopFlow", 21, "A")))
                        .build()));
        assertTrue(iterations.getMessage().contains("maxIterations"));

        IllegalArgumentException collision = assertThrows(IllegalArgumentException.class, () ->
                service.applyWorkflowPlan(AGENT_ID, AiAgentWorkflowPlan.builder()
                        .agents(List.of(agent("SameName", "提示词", "描述", null)))
                        .workflows(List.of(workflow("sequential", "SameName", 3, "SameName")))
                        .build()));
        assertTrue(collision.getMessage().contains("重复"));
        verify(configRepository, never()).upsert(any());
    }

    @Test
    void inheritedInstructionKeepsHiddenPromptFlagWhenRecordHidden() {
        AiAgentConfigRecord hiddenRecord = record(1, configWithExistingAgent(), true);
        hiddenRecord.getConfig().getModule().getAgents().get(0).setPromptHidden(null);
        when(configRepository.findByAgentId(AGENT_ID)).thenReturn(hiddenRecord);

        service.applyWorkflowPlan(AGENT_ID, AiAgentWorkflowPlan.builder()
                .agents(List.of(agent("PlannerAgent", null, null, null)))
                .entry("PlannerAgent")
                .build());

        assertEquals(Boolean.TRUE, hiddenRecord.getConfig().getModule().getAgents().get(0).getPromptHidden());
    }

    private static AiAgentConfigRecord record(int revision, AiAgentConfigTableVO config, boolean promptHidden) {
        return AiAgentConfigRecord.builder()
                .config(config)
                .revision(revision)
                .promptHidden(promptHidden)
                .build();
    }

    private static AiAgentConfigTableVO configWithExistingAgent() {
        AiAgentConfigTableVO config = new AiAgentConfigTableVO();
        config.setIsEnabled(true);
        config.setAppName("agent_100004");
        AiAgentConfigTableVO.Agent main = new AiAgentConfigTableVO.Agent();
        main.setAgentId(AGENT_ID);
        main.setAgentName("测试智能体");
        main.setAgentDesc("测试描述");
        config.setAgent(main);

        AiAgentConfigTableVO.Module module = new AiAgentConfigTableVO.Module();
        AiAgentConfigTableVO.Module.AiApi aiApi = new AiAgentConfigTableVO.Module.AiApi();
        aiApi.setBaseUrl("http://127.0.0.1:7864");
        aiApi.setApiKey("sk-test");
        aiApi.setCompletionsPath("v1/chat/completions");
        aiApi.setEmbeddingsPath("v1/embeddings");
        module.setAiApi(aiApi);
        AiAgentConfigTableVO.Module.ChatModel chatModel = new AiAgentConfigTableVO.Module.ChatModel();
        chatModel.setModel("glm-5.3-flash");
        chatModel.setToolMcpList(new ArrayList<>());
        module.setChatModel(chatModel);

        AiAgentConfigTableVO.Module.Agent planner = agent("PlannerAgent", "原规划提示词", "原描述", "plan");
        planner.setPromptHidden(false);
        module.setAgents(new ArrayList<>(List.of(planner)));
        module.setAgentWorkflows(new ArrayList<>());
        AiAgentConfigTableVO.Module.Runner runner = new AiAgentConfigTableVO.Module.Runner();
        runner.setAgentName("PlannerAgent");
        module.setRunner(runner);
        config.setModule(module);
        return config;
    }

    private static AiAgentConfigTableVO.Module.Agent agent(String name, String instruction,
                                                         String description, String outputKey) {
        AiAgentConfigTableVO.Module.Agent agent = new AiAgentConfigTableVO.Module.Agent();
        agent.setName(name);
        agent.setInstruction(instruction);
        agent.setDescription(description);
        agent.setOutputKey(outputKey);
        return agent;
    }

    private static AiAgentConfigTableVO.Module.AgentWorkflow workflow(String type, String name,
                                                                     int maxIterations, String... subAgents) {
        AiAgentConfigTableVO.Module.AgentWorkflow workflow = new AiAgentConfigTableVO.Module.AgentWorkflow();
        workflow.setType(type);
        workflow.setName(name);
        workflow.setMaxIterations(maxIterations);
        workflow.setSubAgents(List.of(subAgents));
        return workflow;
    }
}