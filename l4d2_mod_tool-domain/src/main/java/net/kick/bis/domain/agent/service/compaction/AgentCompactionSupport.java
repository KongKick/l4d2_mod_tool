package net.kick.bis.domain.agent.service.compaction;

/*
 * 文件职责：上下文压缩装配辅助——校验压缩参数、构造 ADK EventsCompactionConfig，并规范化 ADK App 名称。
 * 所属领域：agent / service.compaction。
 * 关键依赖：ADK EventsCompactionConfig/LlmEventSummarizer/SimSpringAI、属性类 AiAgentAutoConfigProperties.Compaction。
 * 被谁调用：RunnerNode 创建 Runner 时构造压缩配置；AiAgentConfigServiceImpl 的默认 appName 规则与这里保持一致。
 * 数据来源/去向：ai.agent.config.compaction + 摘要模型 → EventsCompactionConfig；appName → ADK App 合法标识。
 * 结构说明：
 *   1) 滑动窗口与 token 阈值两套压缩可同时启用，也可仅启用滑动窗口；
 *   2) 摘要器固定使用传入的“无工具”ChatModel，避免摘要请求误触发 MCP 工具调用；
 *   3) 摘要器外包 FailSafeEventSummarizer，摘要失败只跳过压缩、不破坏对话。
 */

import com.google.adk.summarizer.BaseEventSummarizer;
import com.google.adk.summarizer.EventsCompactionConfig;
import com.google.adk.summarizer.LlmEventSummarizer;
import net.kick.bis.domain.agent.model.valobj.properties.AiAgentAutoConfigProperties;
import net.kick.bis.domain.agent.service.optimize.SimSpringAI;
import org.springframework.ai.chat.model.ChatModel;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 会话上下文压缩装配辅助方法。
 */
public final class AgentCompactionSupport {

    /** ADK App.Builder 对 appName 的约束：合法标识符且不能是保留字 user。 */
    private static final Pattern APP_NAME_PATTERN = Pattern.compile("[a-zA-Z_][a-zA-Z0-9_]*");

    /**
     * 中文摘要 prompt：重点保留用户目标、已确认事实、工具操作结果、文件/Mod 信息与待办。
     * 占位符 {conversation_history} 由 LlmEventSummarizer 替换为格式化后的历史事件。
     */
    public static final String SUMMARY_PROMPT_TEMPLATE = """
            你是会话上下文压缩摘要器。请把下面的对话历史压缩成一份简洁、可继续对话使用的摘要。

            必须保留：
            1. 用户的核心目标、明确要求和偏好；
            2. 已确认的事实、关键结论、重要参数、路径、Mod 名称、文件或工具操作结果；
            3. 已完成的操作、尚未解决的问题以及下一步待办；
            4. 用户明确禁止或提醒过的事项。

            要求：只依据给定历史，不要编造；合并重复信息；按条目输出；忽略寒暄和无关细节。

            {conversation_history}
            """;

    private AgentCompactionSupport() {
    }

    /**
     * 把配置里的 appName 规范化为 ADK App 接受的合法标识符。
     *
     * <p>历史默认值是 {@code agent-<agentId>}（含连字符），而 ADK App.Builder 只允许
     * {@code [a-zA-Z_][a-zA-Z0-9_]*}；不兼容的字符统一替换为下划线，数字开头补下划线，
     * 保留字 user 改写为 user_app。合法名称原样返回，保证既有会话的 app_name 不受影响。
     *
     * @param appName 配置的原始 appName
     * @param agentId 智能体 id（原始 appName 为空时兜底生成）
     * @return 合法的 ADK App / Runner appName
     */
    public static String normalizeAppName(String appName, String agentId) {
        String raw = appName == null ? "" : appName.trim();
        if (raw.isEmpty()) {
            raw = "agent_" + sanitizeSegment(agentId);
        }
        String normalized = raw.replaceAll("[^a-zA-Z0-9_]", "_");
        if (normalized.isEmpty()) {
            normalized = "agent_" + sanitizeSegment(agentId);
        }
        char first = normalized.charAt(0);
        boolean validFirst = (first >= 'a' && first <= 'z')
                || (first >= 'A' && first <= 'Z')
                || first == '_';
        if (!validFirst) {
            normalized = "_" + normalized;
        }
        if ("user".equals(normalized)) {
            normalized = "user_app";
        }
        return APP_NAME_PATTERN.matcher(normalized).matches() ? normalized : "agent_" + sanitizeSegment(agentId);
    }

    /**
     * 根据配置构造 ADK 压缩配置。
     *
     * @param properties          压缩参数；为 null 或 enabled=false 时返回 null（不启用压缩）
     * @param summarizerChatModel 摘要专用 ChatModel（必须不携带 MCP/技能工具回调）
     * @param modelName           模型名称，用于摘要请求与日志展示
     * @return 压缩配置；未启用时返回 null
     * @throws IllegalArgumentException 参数不合法时抛出
     */
    public static EventsCompactionConfig buildConfig(
            AiAgentAutoConfigProperties.Compaction properties,
            ChatModel summarizerChatModel,
            String modelName) {
        if (properties == null || !properties.isEnabled()) {
            return null;
        }

        int interval = properties.getCompactionInterval();
        int overlap = properties.getOverlapSize();
        Integer tokenThreshold = properties.getTokenThreshold();
        Integer retentionSize = properties.getEventRetentionSize();

        if (interval <= 0) {
            throw new IllegalArgumentException("上下文压缩配置错误：compaction-interval 必须大于 0");
        }
        if (overlap < 0 || overlap >= interval) {
            throw new IllegalArgumentException("上下文压缩配置错误：overlap-size 必须满足 0 <= overlap-size < compaction-interval");
        }
        if ((tokenThreshold == null) != (retentionSize == null)) {
            throw new IllegalArgumentException(
                    "上下文压缩配置错误：token-threshold 与 event-retention-size 必须同时配置或同时留空");
        }
        if (tokenThreshold != null && tokenThreshold <= 0) {
            throw new IllegalArgumentException("上下文压缩配置错误：token-threshold 必须大于 0");
        }
        if (retentionSize != null && retentionSize <= 0) {
            throw new IllegalArgumentException("上下文压缩配置错误：event-retention-size 必须大于 0");
        }
        Objects.requireNonNull(summarizerChatModel, "摘要模型不能为空");
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalArgumentException("上下文压缩配置错误：模型名称不能为空");
        }

        BaseEventSummarizer summarizer = new FailSafeEventSummarizer(
                new LlmEventSummarizer(new SimSpringAI(summarizerChatModel, modelName), SUMMARY_PROMPT_TEMPLATE));
        return new EventsCompactionConfig(interval, overlap, summarizer, tokenThreshold, retentionSize);
    }

    /** 把任意字符串清洗为可拼进标识符的片段（只保留字母、数字、下划线）。 */
    private static String sanitizeSegment(String value) {
        String raw = value == null ? "" : value.trim();
        String sanitized = raw.replaceAll("[^a-zA-Z0-9_]", "_");
        return sanitized.isEmpty() ? "default" : sanitized;
    }
}