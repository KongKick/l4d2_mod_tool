package net.kick.bis.test.agent;

/*
 * 文件职责：RunnerNode 上下文压缩装配测试——验证 App 路线、appName 规范化、插件迁移与 EventsCompactionConfig 挂载。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、ReflectionTestUtils、ADK Runner/EventsCompactionConfig、OpenAiApi。
 */

import com.google.adk.agents.BaseAgent;
import com.google.adk.runner.Runner;
import com.google.adk.summarizer.EventsCompactionConfig;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.model.valobj.properties.AiAgentAutoConfigProperties;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.domain.agent.service.armory.node.RunnerNode;
import net.kick.bis.domain.agent.service.session.SqliteSessionService;
import net.kick.bis.domain.agent.service.toolbackup.ToolContextPropagationPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * RunnerNode 测试。
 */
class RunnerNodeCompactionTest {

    private RunnerNode runnerNode;
    private AiAgentAutoConfigProperties properties;
    private SqliteSessionService sessionService;

    @BeforeEach
    void setUp() {
        runnerNode = new RunnerNode();
        sessionService = mock(SqliteSessionService.class);
        properties = new AiAgentAutoConfigProperties();
        ReflectionTestUtils.setField(runnerNode, "sqliteSessionService", sessionService);
        ReflectionTestUtils.setField(runnerNode, "aiAgentAutoConfigProperties", properties);
        // 使用真实插件实例，验证 plugins 被迁移进 App 而不是留在 Runner.Builder
        ReflectionTestUtils.setField(runnerNode, "toolContextPropagationPlugin", new ToolContextPropagationPlugin());
    }

    @Test
    void doApplyBuildsAppRunnerWithCompactionAndNormalizesLegacyAppName() {
        AiAgentConfigTableVO config = config("agent-100002", "deepseek-v4.1-flash");
        ArmoryCommandEntity command = ArmoryCommandEntity.builder().aiAgentConfigTableVO(config).build();
        DefaultArmoryFactory.DynamicContext context = context();

        AiAgentRegisterVO register = ReflectionTestUtils.invokeMethod(runnerNode, "doApply", command, context);

        assertNotNull(register);
        assertEquals("agent_100002", register.getAppName());
        Runner runner = register.getRunner();
        assertNotNull(runner);
        assertEquals("agent_100002", runner.appName());

        EventsCompactionConfig compaction = (EventsCompactionConfig) ReflectionTestUtils.getField(runner, "eventsCompactionConfig");
        assertNotNull(compaction);
        assertEquals(6, compaction.compactionInterval());
        assertEquals(1, compaction.overlapSize());
        assertEquals(48000, compaction.tokenThreshold());
        assertEquals(10, compaction.eventRetentionSize());
        assertNotNull(compaction.summarizer());

        // 插件从 Runner.Builder 挪到 App.Builder 后仍应生效
        assertTrue(runner.pluginManager().getPlugin("tool_context_propagation").isPresent());
    }

    @Test
    void doApplyUsesAppRouteWithoutCompactionWhenDisabled() {
        properties.getCompaction().setEnabled(false);
        AiAgentConfigTableVO config = config("l4d2_mod_agent", "deepseek-v4.1-flash");
        ArmoryCommandEntity command = ArmoryCommandEntity.builder().aiAgentConfigTableVO(config).build();

        AiAgentRegisterVO register = ReflectionTestUtils.invokeMethod(
                runnerNode, "doApply", command, context());

        assertNotNull(register);
        assertEquals("l4d2_mod_agent", register.getRunner().appName());
        assertNull(ReflectionTestUtils.getField(register.getRunner(), "eventsCompactionConfig"));
        assertTrue(register.getRunner().pluginManager().getPlugin("tool_context_propagation").isPresent());
    }

    @Test
    void doApplyRejectsCompactionWhenModelNameMissing() {
        AiAgentConfigTableVO config = config("l4d2_mod_agent", " ");
        ArmoryCommandEntity command = ArmoryCommandEntity.builder().aiAgentConfigTableVO(config).build();

        Exception ex = org.junit.jupiter.api.Assertions.assertThrows(Exception.class,
                () -> ReflectionTestUtils.invokeMethod(runnerNode, "doApply", command, context()));

        String message = ex.getMessage() == null && ex.getCause() != null
                ? ex.getCause().getMessage() : ex.getMessage();
        assertNotNull(message);
        assertTrue(message.contains("chat-model.model"));
    }

    private DefaultArmoryFactory.DynamicContext context() {
        BaseAgent rootAgent = mock(BaseAgent.class);
        return DefaultArmoryFactory.DynamicContext.builder()
                .lastAgent(rootAgent)
                .openAiApi(mock(OpenAiApi.class))
                .build();
    }

    private static AiAgentConfigTableVO config(String appName, String modelName) {
        AiAgentConfigTableVO config = new AiAgentConfigTableVO();
        config.setAppName(appName);

        AiAgentConfigTableVO.Agent agent = new AiAgentConfigTableVO.Agent();
        agent.setAgentId("100002");
        agent.setAgentName("L4D2游戏助手");
        agent.setAgentDesc("测试");
        config.setAgent(agent);

        AiAgentConfigTableVO.Module module = new AiAgentConfigTableVO.Module();
        AiAgentConfigTableVO.Module.ChatModel chatModel = new AiAgentConfigTableVO.Module.ChatModel();
        chatModel.setModel(modelName);
        module.setChatModel(chatModel);
        config.setModule(module);
        return config;
    }
}