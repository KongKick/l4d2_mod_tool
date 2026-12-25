package net.kick.bis.test.agent;

/*
 * 文件职责：AgentCompactionSupport 单元测试——覆盖 appName 规范化与 EventsCompactionConfig 参数校验/装配。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、AiAgentAutoConfigProperties、AgentCompactionSupport。
 */

import com.google.adk.summarizer.EventsCompactionConfig;
import net.kick.bis.domain.agent.model.valobj.properties.AiAgentAutoConfigProperties;
import net.kick.bis.domain.agent.service.compaction.AgentCompactionSupport;
import net.kick.bis.domain.agent.service.compaction.FailSafeEventSummarizer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * AgentCompactionSupport 测试。
 */
class AgentCompactionSupportTest {

    @Test
    void normalizeAppNameKeepsValidIdentifierUnchanged() {
        assertEquals("l4d2_mod_agent", AgentCompactionSupport.normalizeAppName("l4d2_mod_agent", "100002"));
        assertEquals("agent_100002", AgentCompactionSupport.normalizeAppName("agent_100002", "100002"));
    }

    @Test
    void normalizeAppNameRepairsLegacyHyphenAndIllegalCharacters() {
        // 旧默认值 agent-<agentId> 含连字符，ADK App.Builder 会拒绝
        assertEquals("agent_100002", AgentCompactionSupport.normalizeAppName("agent-100002", "100002"));
        // 数字开头补下划线
        assertEquals("_123abc", AgentCompactionSupport.normalizeAppName("123abc", "100002"));
        // 空白与特殊字符统一替换为下划线并 trim
        assertEquals("a_b_c", AgentCompactionSupport.normalizeAppName(" a.b:c ", "100002"));
        // 保留字 user 改写
        assertEquals("user_app", AgentCompactionSupport.normalizeAppName("user", "100002"));
    }

    @Test
    void normalizeAppNameFallsBackToAgentIdWhenBlank() {
        assertEquals("agent_100002", AgentCompactionSupport.normalizeAppName(null, "100002"));
        assertEquals("agent_100002", AgentCompactionSupport.normalizeAppName("  ", "100002"));
        assertEquals("agent_a_b", AgentCompactionSupport.normalizeAppName("", "a-b"));
    }

    @Test
    void buildConfigReturnsNullWhenDisabled() {
        AiAgentAutoConfigProperties.Compaction props = new AiAgentAutoConfigProperties.Compaction();
        props.setEnabled(false);
        ChatModel chatModel = mock(ChatModel.class);

        assertNull(AgentCompactionSupport.buildConfig(null, chatModel, "deepseek-v4.1-flash"));
        assertNull(AgentCompactionSupport.buildConfig(props, chatModel, "deepseek-v4.1-flash"));
    }

    @Test
    void buildConfigMapsAllCompactionFieldsAndWrapsSummarizer() {
        AiAgentAutoConfigProperties.Compaction props = new AiAgentAutoConfigProperties.Compaction();
        props.setCompactionInterval(4);
        props.setOverlapSize(1);
        props.setTokenThreshold(32000);
        props.setEventRetentionSize(8);
        ChatModel chatModel = mock(ChatModel.class);

        EventsCompactionConfig config = AgentCompactionSupport.buildConfig(
                props, chatModel, "deepseek-v4.1-flash");

        assertNotNull(config);
        assertEquals(4, config.compactionInterval());
        assertEquals(1, config.overlapSize());
        assertEquals(32000, config.tokenThreshold());
        assertEquals(8, config.eventRetentionSize());
        assertTrue(config.hasSlidingWindowCompactionConfig());
        assertTrue(config.summarizer() instanceof FailSafeEventSummarizer);
    }

    @Test
    void buildConfigAllowsSlidingWindowOnlyWhenTokenPairIsBlank() {
        AiAgentAutoConfigProperties.Compaction props = new AiAgentAutoConfigProperties.Compaction();
        props.setTokenThreshold(null);
        props.setEventRetentionSize(null);
        ChatModel chatModel = mock(ChatModel.class);

        EventsCompactionConfig config = AgentCompactionSupport.buildConfig(
                props, chatModel, "deepseek-v4.1-flash");

        assertNotNull(config);
        assertNull(config.tokenThreshold());
        assertNull(config.eventRetentionSize());
        assertTrue(config.summarizer() != null);
    }

    @Test
    void buildConfigRejectsInvalidParameters() {
        ChatModel chatModel = mock(ChatModel.class);

        AiAgentAutoConfigProperties.Compaction zeroInterval = new AiAgentAutoConfigProperties.Compaction();
        zeroInterval.setCompactionInterval(0);
        assertThrows(IllegalArgumentException.class,
                () -> AgentCompactionSupport.buildConfig(zeroInterval, chatModel, "m"));

        AiAgentAutoConfigProperties.Compaction overlapTooLarge = new AiAgentAutoConfigProperties.Compaction();
        overlapTooLarge.setCompactionInterval(3);
        overlapTooLarge.setOverlapSize(3);
        assertThrows(IllegalArgumentException.class,
                () -> AgentCompactionSupport.buildConfig(overlapTooLarge, chatModel, "m"));

        AiAgentAutoConfigProperties.Compaction halfPair = new AiAgentAutoConfigProperties.Compaction();
        halfPair.setTokenThreshold(1000);
        halfPair.setEventRetentionSize(null);
        assertThrows(IllegalArgumentException.class,
                () -> AgentCompactionSupport.buildConfig(halfPair, chatModel, "m"));

        AiAgentAutoConfigProperties.Compaction zeroRetention = new AiAgentAutoConfigProperties.Compaction();
        zeroRetention.setTokenThreshold(1000);
        zeroRetention.setEventRetentionSize(0);
        assertThrows(IllegalArgumentException.class,
                () -> AgentCompactionSupport.buildConfig(zeroRetention, chatModel, "m"));

        AiAgentAutoConfigProperties.Compaction enabled = new AiAgentAutoConfigProperties.Compaction();
        assertThrows(IllegalArgumentException.class,
                () -> AgentCompactionSupport.buildConfig(enabled, chatModel, " "));
    }
}