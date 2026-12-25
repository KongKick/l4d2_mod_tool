package net.kick.bis.domain.agent.service.compaction;

/*
 * 文件职责：上下文压缩摘要器的故障隔离装饰器——摘要失败只记录告警并跳过本次压缩，绝不把错误抛给对话主流程。
 * 所属领域：agent / service.compaction。
 * 关键依赖：ADK BaseEventSummarizer、Event、RxJava Maybe。
 * 被谁调用：AgentCompactionSupport 在构建 EventsCompactionConfig 时包装 LlmEventSummarizer。
 * 数据来源/去向：压缩事件列表 → 委托摘要器 → 压缩 Event（补齐 eventId 后返回）。
 * 结构说明：
 *   1) 同步异常与异步 Maybe error 都转为 Maybe.empty()，ADK 压缩器收到空结果会自动跳过；
 *   2) LlmEventSummarizer 生成的 Event 未设置 id，这里统一补 UUID，保证 SQLite 落库与事件 JSON 一致。
 */

import com.google.adk.events.Event;
import com.google.adk.summarizer.BaseEventSummarizer;
import io.reactivex.rxjava3.core.Maybe;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Objects;

/**
 * 容错事件摘要器：摘要失败不影响主对话。
 */
@Slf4j
public class FailSafeEventSummarizer implements BaseEventSummarizer {

    private final BaseEventSummarizer delegate;

    public FailSafeEventSummarizer(BaseEventSummarizer delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate 不能为空");
    }

    @Override
    public Maybe<Event> summarizeEvents(List<Event> events) {
        Maybe<Event> result;
        try {
            result = delegate.summarizeEvents(events);
        } catch (RuntimeException e) {
            log.warn("[EventCompaction] 摘要器同步异常，跳过本次压缩: {}", e.getMessage(), e);
            return Maybe.empty();
        }
        if (result == null) {
            return Maybe.empty();
        }
        return result
                .map(FailSafeEventSummarizer::ensureEventIdentity)
                .doOnError(e -> log.warn("[EventCompaction] 生成会话摘要失败，跳过本次压缩: {}", e.getMessage(), e))
                .onErrorComplete();
    }

    /** 补齐事件 id：ADK 默认摘要事件没有 id，而会话事件表与回放都依赖稳定 eventId。 */
    private static Event ensureEventIdentity(Event event) {
        if (event == null) {
            return null;
        }
        if (event.id() != null && !event.id().isBlank()) {
            return event;
        }
        return event.toBuilder().id(Event.generateEventId()).build();
    }
}