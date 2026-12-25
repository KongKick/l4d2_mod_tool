package net.kick.bis.test.agent;

/*
 * 文件职责：SqliteSessionService 单元测试——覆盖会话创建、读取还原、事件追加、逻辑删除与归属校验。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、ReflectionTestUtils、Jackson ObjectMapper、ADK Session/Event。
 * 说明：仓储端口用 Mock 隔离 SQLite，重点验证 ADK 语义（stateDelta 合并、partial 不落库、事件 JSON 还原）。
 */

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.adk.events.Event;
import com.google.adk.events.EventActions;
import com.google.adk.events.EventCompaction;
import com.google.adk.sessions.GetSessionConfig;
import com.google.adk.sessions.Session;
import com.google.adk.sessions.SessionException;
import com.google.adk.sessions.SessionNotFoundException;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import net.kick.bis.domain.agent.adapter.repository.IAiChatEventRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiChatSessionRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatEventRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import net.kick.bis.domain.agent.service.session.SqliteSessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * SqliteSessionService 测试。
 */
class SqliteSessionServiceTest {

    private SqliteSessionService sessionService;
    private IAiChatSessionRepository sessionRepository;
    private IAiChatEventRepository eventRepository;

    @BeforeEach
    void setUp() {
        sessionService = new SqliteSessionService();
        sessionRepository = mock(IAiChatSessionRepository.class);
        eventRepository = mock(IAiChatEventRepository.class);
        ReflectionTestUtils.setField(sessionService, "aiChatSessionRepository", sessionRepository);
        ReflectionTestUtils.setField(sessionService, "aiChatEventRepository", eventRepository);
        ReflectionTestUtils.setField(sessionService, "objectMapper", new ObjectMapper());
    }

    @Test
    void createSessionPersistsSessionRecordAndReturnsInMemorySession() {
        when(sessionRepository.findById(anyString())).thenReturn(null);

        Session created = sessionService
                .createSession("app1", "u1", new ConcurrentHashMap<>(Map.of("k", "v")), null)
                .blockingGet();

        assertNotNull(created.id());
        assertEquals("app1", created.appName());
        assertEquals("u1", created.userId());
        assertEquals("v", created.state().get("k"));
        assertTrue(created.events().isEmpty());

        ArgumentCaptor<AiChatSessionRecord> captor = ArgumentCaptor.forClass(AiChatSessionRecord.class);
        verify(sessionRepository).create(captor.capture());
        AiChatSessionRecord record = captor.getValue();
        assertEquals(created.id(), record.getSessionId());
        assertEquals("app1", record.getAppName());
        assertEquals("u1", record.getUserId());
        assertEquals(0, record.getVersion());
        assertEquals(0, record.getEventCount());
        assertTrue(record.getStateJson().contains("\"k\":\"v\""));
    }

    @Test
    void createSessionRejectsDuplicateSessionId() {
        when(sessionRepository.findById("dup")).thenReturn(AiChatSessionRecord.builder().sessionId("dup").build());

        assertThrows(SessionException.class,
                () -> sessionService.createSession("app1", "u1", null, "dup").blockingGet());
    }

    @Test
    void getSessionRestoresStateAndEventsAndFiltersRecentEvents() {
        when(sessionRepository.findById("s1")).thenReturn(sessionRecord("s1", "app1", "u1", "{\"k\":\"v\"}"));
        Event e1 = textEvent("e1", "user", "你好", 1000L);
        Event e2 = textEvent("e2", "model", "你好呀", 2000L);
        when(eventRepository.findAllBySessionId("s1")).thenReturn(List.of(
                eventRecord(1L, "e1", e1),
                eventRecord(2L, "e2", e2)
        ));

        Session session = sessionService.getSession("app1", "u1", "s1", Optional.empty()).blockingGet();
        assertNotNull(session);
        assertEquals("v", session.state().get("k"));
        assertEquals(2, session.events().size());
        assertEquals("e1", session.events().get(0).id());
        assertEquals("e2", session.events().get(1).id());

        GetSessionConfig recentOne = GetSessionConfig.builder().numRecentEvents(1).build();
        Session filtered = sessionService
                .getSession("app1", "u1", "s1", Optional.of(recentOne))
                .blockingGet();
        assertNotNull(filtered);
        assertEquals(1, filtered.events().size());
        assertEquals("e2", filtered.events().get(0).id());
    }

    @Test
    void getSessionReturnsEmptyWhenAppOrUserMismatch() {
        when(sessionRepository.findById("s1")).thenReturn(sessionRecord("s1", "app1", "u1", "{}"));

        assertNull(sessionService.getSession("other-app", "u1", "s1", Optional.empty()).blockingGet());
        assertNull(sessionService.getSession("app1", "other-user", "s1", Optional.empty()).blockingGet());
    }

    @Test
    void appendEventIgnoresPartialEvents() {
        Event partial = Event.builder()
                .id("p1")
                .author("model")
                .invocationId("inv1")
                .timestamp(100L)
                .partial(true)
                .content(Content.builder().role("model").parts(List.of(Part.fromText("增量"))).build())
                .build();
        Session session = newSession("s1");

        Event returned = sessionService.appendEvent(session, partial).blockingGet();

        assertSame(partial, returned);
        assertTrue(session.events().isEmpty());
        verifyNoInteractions(sessionRepository, eventRepository);
    }

    @Test
    void appendEventMergesStateDeltaAndPersistsEventAndCasUpdate() {
        when(sessionRepository.findById("s1")).thenReturn(sessionRecord("s1", "app1", "u1", "{}"));
        when(sessionRepository.appendEventAndCasUpdate(any(AiChatEventRecord.class), anyString(), eq(2), anyLong()))
                .thenReturn(10L);
        Event event = Event.builder()
                .id("e1")
                .author("user")
                .invocationId("inv1")
                .timestamp(12345L)
                .content(Content.builder().role("user").parts(List.of(Part.fromText("hello"))).build())
                .actions(EventActions.builder()
                        .stateDelta(new ConcurrentHashMap<>(Map.of("k", "v")))
                        .build())
                .build();
        Session session = newSession("s1");

        Event returned = sessionService.appendEvent(session, event).blockingGet();

        assertSame(event, returned);
        assertEquals("v", session.state().get("k"));
        assertEquals(1, session.events().size());

        ArgumentCaptor<AiChatEventRecord> eventCaptor = ArgumentCaptor.forClass(AiChatEventRecord.class);
        ArgumentCaptor<String> stateCaptor = ArgumentCaptor.forClass(String.class);
        verify(sessionRepository).appendEventAndCasUpdate(eventCaptor.capture(), stateCaptor.capture(), eq(2), eq(12345L));
        assertEquals("s1", eventCaptor.getValue().getSessionId());
        assertEquals("e1", eventCaptor.getValue().getEventId());
        assertEquals("inv1", eventCaptor.getValue().getInvocationId());
        assertEquals("user", eventCaptor.getValue().getAuthor());
        assertEquals("user_message", eventCaptor.getValue().getEventType());
        assertEquals("hello", eventCaptor.getValue().getContentText());
        assertTrue(stateCaptor.getValue().contains("\"k\":\"v\""));
    }

    @Test
    void appendEventProjectsCompactionEventTypeAndKeepsFullJson() {
        when(sessionRepository.findById("s1")).thenReturn(sessionRecord("s1", "app1", "u1", "{}"));
        when(sessionRepository.appendEventAndCasUpdate(any(AiChatEventRecord.class), anyString(), eq(2), anyLong()))
                .thenReturn(11L);
        Content summary = Content.builder().role("model").parts(List.of(Part.fromText("历史摘要"))).build();
        Event compactionEvent = Event.builder()
                .id("c1")
                .author("user")
                .invocationId("inv-compact")
                .timestamp(20000L)
                .actions(EventActions.builder()
                        .compaction(EventCompaction.builder()
                                .startTimestamp(1000L)
                                .endTimestamp(19000L)
                                .compactedContent(summary)
                                .build())
                        .build())
                .build();
        Session session = newSession("s1");

        sessionService.appendEvent(session, compactionEvent).blockingGet();

        ArgumentCaptor<AiChatEventRecord> eventCaptor = ArgumentCaptor.forClass(AiChatEventRecord.class);
        verify(sessionRepository).appendEventAndCasUpdate(eventCaptor.capture(), anyString(), eq(2), eq(20000L));
        AiChatEventRecord saved = eventCaptor.getValue();
        assertEquals("compaction", saved.getEventType());
        assertTrue(saved.getContentText().isEmpty());
        // 完整 JSON 必须能还原压缩动作（start/end + compactedContent），否则重启后上下文压缩失效
        Event restored = Event.fromJson(saved.getEventJson());
        assertTrue(restored.actions().compaction().isPresent());
        assertEquals(1000L, restored.actions().compaction().get().startTimestamp());
        assertEquals(19000L, restored.actions().compaction().get().endTimestamp());
        assertEquals("历史摘要", restored.actions().compaction().get().compactedContent()
                .parts().orElseThrow().get(0).text().orElse(""));
    }

    @Test
    void appendEventConvertsVersionConflictToSessionException() {
        when(sessionRepository.findById("s1")).thenReturn(sessionRecord("s1", "app1", "u1", "{}"));
        when(sessionRepository.appendEventAndCasUpdate(any(AiChatEventRecord.class), anyString(), eq(2), anyLong()))
                .thenThrow(new IllegalStateException("version conflict"));
        Event event = textEvent("e1", "user", "hello", 1000L);
        Session session = newSession("s1");

        assertThrows(SessionException.class, () -> sessionService.appendEvent(session, event).blockingGet());
    }

    @Test
    void deleteSessionLogicallyDeletesOwnedSessionAndRejectsWrongUser() {
        when(sessionRepository.findById("s1")).thenReturn(sessionRecord("s1", "app1", "u1", "{}"));

        sessionService.deleteSession("app1", "u1", "s1").blockingAwait();
        verify(sessionRepository).logicalDelete("s1");

        assertThrows(SessionNotFoundException.class,
                () -> sessionService.deleteSession("app1", "other-user", "s1").blockingAwait());
        verify(sessionRepository, never()).logicalDelete("other-id");
    }

    private static Session newSession(String sessionId) {
        return Session.builder(sessionId)
                .appName("app1")
                .userId("u1")
                .state(new ConcurrentHashMap<>())
                .events(new ArrayList<>())
                .lastUpdateTime(Instant.now())
                .build();
    }

    private static AiChatSessionRecord sessionRecord(String sessionId, String appName, String userId, String stateJson) {
        return AiChatSessionRecord.builder()
                .sessionId(sessionId)
                .appName(appName)
                .userId(userId)
                .stateJson(stateJson)
                .version(2)
                .eventCount(0)
                .lastMessageAt(1000L)
                .createTime(LocalDateTime.now())
                .updateTime(LocalDateTime.now())
                .build();
    }

    private static Event textEvent(String id, String author, String text, long timestamp) {
        return Event.builder()
                .id(id)
                .author(author)
                .invocationId("inv1")
                .timestamp(timestamp)
                .content(Content.builder().role(author).parts(List.of(Part.fromText(text))).build())
                .build();
    }

    private static AiChatEventRecord eventRecord(long seq, String eventId, Event event) {
        return AiChatEventRecord.builder()
                .seq(seq)
                .eventId(eventId)
                .sessionId("s1")
                .invocationId(event.invocationId())
                .author(event.author())
                .eventType("user".equals(event.author()) ? "user_message" : "model_message")
                .contentText("")
                .eventJson(event.toJson())
                .timestampMs(event.timestamp())
                .build();
    }
}