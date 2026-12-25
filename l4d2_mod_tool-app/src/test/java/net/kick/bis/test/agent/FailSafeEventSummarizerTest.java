package net.kick.bis.test.agent;

/*
 * 文件职责：FailSafeEventSummarizer 单元测试——成功时补齐事件 id，失败/空结果时静默跳过压缩。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、RxJava Maybe、ADK Event/BaseEventSummarizer。
 */

import com.google.adk.events.Event;
import com.google.adk.summarizer.BaseEventSummarizer;
import io.reactivex.rxjava3.core.Maybe;
import net.kick.bis.domain.agent.service.compaction.FailSafeEventSummarizer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * FailSafeEventSummarizer 测试。
 */
class FailSafeEventSummarizerTest {

    @Test
    void addsEventIdWhenDelegateReturnsEventWithoutId() {
        BaseEventSummarizer delegate = mock(BaseEventSummarizer.class);
        Event summaryWithoutId = Event.builder()
                .author("user")
                .invocationId("inv-x")
                .timestamp(1000L)
                .build();
        when(delegate.summarizeEvents(anyList())).thenReturn(Maybe.just(summaryWithoutId));

        FailSafeEventSummarizer summarizer = new FailSafeEventSummarizer(delegate);
        Event result = summarizer.summarizeEvents(List.of()).blockingGet();

        assertNotNull(result);
        assertNotNull(result.id());
        assertFalse(result.id().isBlank());
        assertEquals("inv-x", result.invocationId());
        assertEquals(1000L, result.timestamp());
    }

    @Test
    void swallowsAsyncSummarizerErrorAndSkipsCompaction() {
        BaseEventSummarizer delegate = mock(BaseEventSummarizer.class);
        when(delegate.summarizeEvents(anyList())).thenReturn(Maybe.error(new RuntimeException("模型超时")));

        FailSafeEventSummarizer summarizer = new FailSafeEventSummarizer(delegate);

        assertTrue(summarizer.summarizeEvents(List.of()).isEmpty().blockingGet());
    }

    @Test
    void swallowsSyncExceptionAndSkipsCompaction() {
        BaseEventSummarizer delegate = mock(BaseEventSummarizer.class);
        when(delegate.summarizeEvents(anyList())).thenThrow(new IllegalStateException("参数异常"));

        FailSafeEventSummarizer summarizer = new FailSafeEventSummarizer(delegate);

        assertTrue(summarizer.summarizeEvents(List.of()).isEmpty().blockingGet());
    }
}