package net.kick.bis.domain.agent.service.chat;

/*
 * 文件职责：从 ADK 事件流中累计一轮对话的正式文本、思考文本与 token 用量。
 * 所属领域：agent / service.chat。
 * 关键依赖：ADK Event、Part、GenerateContentResponseUsageMetadata。
 * 数据流：ChatService 订阅 Runner.runAsync 时，每个事件喂给 onEvent；回合结束时把快照写入 ai_chat_turn。
 * 结构说明：流式模式下同一轮回答由若干 partial 增量事件 + 1 个最终聚合事件构成：
 *          - partial 事件：跳过“累计输出”，只把本段增量追加到 segment 缓冲；
 *          - 非 partial 事件：用“聚合内容 - 本段已累计增量”算出净增量追加到总文本，然后清空 segment 缓冲。
 *          这与 AgentServiceController#chatStream 的帧拆分逻辑保持一致，保证“界面看到的”和“落库的”是同一份文本。
 */

import com.google.adk.events.Event;
import com.google.genai.types.GenerateContentResponseUsageMetadata;
import com.google.genai.types.Part;

/**
 * 单轮对话的事件流文本 / token 收集器（非线程安全，按单个订阅顺序调用）。
 */
public class TurnTextCollector {

    /** 助手正式回答全文 */
    private final StringBuilder assistantText = new StringBuilder();

    /** 助手思考过程全文 */
    private final StringBuilder thinkingText = new StringBuilder();

    /** 当前模型响应段已通过 partial 事件累计的正式文本（用于抵扣最终聚合事件中的重复部分） */
    private final StringBuilder segmentText = new StringBuilder();

    /** 当前模型响应段已通过 partial 事件累计的思考文本 */
    private final StringBuilder segmentThought = new StringBuilder();

    /** 累计输入 token */
    private int promptTokens;

    /** 累计输出 token */
    private int completionTokens;

    /** 是否见过 usageMetadata（没见过时 token 字段存 null 而不是 0） */
    private boolean hasUsage;

    /**
     * 消费一个事件，更新文本与 token 统计。
     *
     * @param event ADK 事件（可为 null，null 时忽略）
     */
    public void onEvent(Event event) {
        if (event == null) {
            return;
        }
        // 注意：ADK 的 Event#partial() 返回 Optional<Boolean>，必须用 orElse(false) 取值，
        // 不能写成 Boolean.TRUE.equals(event.partial())（Optional 永远不等于 Boolean，会导致增量被当成聚合事件重复累计）。
        boolean partial = event.partial().orElse(false);

        // ---------- 1. 正文 / 思考文本 ----------
        StringBuilder aggregatedText = new StringBuilder();
        StringBuilder aggregatedThought = new StringBuilder();
        if (event.content().isPresent() && event.content().get().parts().isPresent()) {
            for (Part part : event.content().get().parts().get()) {
                if (part.text().isEmpty()) {
                    continue;
                }
                if (Boolean.TRUE.equals(part.thought().orElse(false))) {
                    aggregatedThought.append(part.text().get());
                } else {
                    aggregatedText.append(part.text().get());
                }
            }
        }
        if (partial) {
            // 增量事件：同步计入总文本（中途取消/出错也能保住已生成的部分），并记入本段缓冲用于抵扣最终聚合事件
            segmentText.append(aggregatedText);
            segmentThought.append(aggregatedThought);
            appendDelta(assistantText, aggregatedText.toString());
            appendDelta(thinkingText, aggregatedThought.toString());
        } else {
            // 聚合事件：与已累计的增量做差，得到净增量
            appendDelta(assistantText, diffDelta(aggregatedText.toString(), segmentText.toString()));
            appendDelta(thinkingText, diffDelta(aggregatedThought.toString(), segmentThought.toString()));
            segmentText.setLength(0);
            segmentThought.setLength(0);
        }

        // ---------- 2. token 用量 ----------
        // 流式分片里 usageMetadata 可能是累计值，只在非 partial 事件上累加，避免重复计数
        if (!partial) {
            if (event.usageMetadata().isPresent()) {
                GenerateContentResponseUsageMetadata usage = event.usageMetadata().get();
                promptTokens += usage.promptTokenCount().orElse(0);
                completionTokens += usage.candidatesTokenCount().orElse(0);
                hasUsage = true;
            }
        }
    }

    /** 助手正式回答全文（可能为空串） */
    public String getAssistantText() {
        return assistantText.toString();
    }

    /** 助手思考过程全文（可能为空串） */
    public String getThinkingText() {
        return thinkingText.toString();
    }

    /** 累计输入 token；整个回合没有 usageMetadata 时返回 null */
    public Integer getPromptTokens() {
        return hasUsage ? promptTokens : null;
    }

    /** 累计输出 token；整个回合没有 usageMetadata 时返回 null */
    public Integer getCompletionTokens() {
        return hasUsage ? completionTokens : null;
    }

    /** 追加非空增量 */
    private static void appendDelta(StringBuilder target, String delta) {
        if (delta != null && !delta.isEmpty()) {
            target.append(delta);
        }
    }

    /**
     * 计算聚合内容相对已累计增量的净增量（与 AgentServiceController#consumeFinalDelta 同一规则）。
     *
     * <p>没有流式增量（普通模式）→ 返回全文；聚合内容等于已累计内容 → 空串；
     * 以已累计内容为前缀 → 返回后缀；极端不一致 → 返回空串，宁可不记也不把整段回答重复一遍。
     */
    private static String diffDelta(String aggregated, String segment) {
        if (aggregated == null || aggregated.isEmpty()) {
            return "";
        }
        if (segment == null || segment.isEmpty()) {
            return aggregated;
        }
        if (aggregated.equals(segment)) {
            return "";
        }
        if (aggregated.startsWith(segment)) {
            return aggregated.substring(segment.length());
        }
        return "";
    }
}