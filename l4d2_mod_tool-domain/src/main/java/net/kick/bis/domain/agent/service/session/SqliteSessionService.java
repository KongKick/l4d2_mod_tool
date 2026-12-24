package net.kick.bis.domain.agent.service.session;

/*
 * 文件职责：ADK BaseSessionService 的 SQLite 持久化实现——会话元信息落 ai_chat_session，事件原文落 ai_chat_event。
 * 所属层：domain / agent / service.session。
 * 关键依赖：IAiChatSessionRepository、IAiChatEventRepository、ObjectMapper（Jackson）、ADK Session/Event。
 * 被谁调用：Runner（runAsync 内部自动读写会话）、ChatService（创建会话/流式对话）。
 * 数据来源/去向：ADK Session/Event ↔ 本类 ↔ ai_chat_session / ai_chat_event 表。
 * 结构说明：
 *   1) 写入：appendEvent 只处理非 partial 事件；先按父类约定合并 stateDelta、追加事件到内存 Session，
 *      再通过仓储在同一事务里「insert 事件行 + 乐观锁更新会话 state/version/event_count」。
 *   2) 读取：getSession 用 state_json 还原 Session.state，用 event_json 逐条 Event.fromJson 还原事件流，
 *      保证上下文与重启前完全一致。
 *   3) 局限：ADK 的 app:/user: 前缀状态当前按会话级持久化（存在 state_json 里），跨会话共享状态后续再支持；
 *      temp: 前缀由父类忽略，不落库。
 */

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.adk.events.Event;
import com.google.adk.events.EventActions;
import com.google.adk.sessions.BaseSessionService;
import com.google.adk.sessions.GetSessionConfig;
import com.google.adk.sessions.ListEventsResponse;
import com.google.adk.sessions.ListSessionsResponse;
import com.google.adk.sessions.Session;
import com.google.adk.sessions.SessionException;
import com.google.adk.sessions.SessionNotFoundException;
import com.google.genai.types.Part;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Single;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.adapter.repository.IAiChatEventRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiChatSessionRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatEventRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 基于 SQLite 的 ADK 会话服务实现。
 *
 * <p>替换 InMemorySessionService / InMemoryRunner 的内部会话存储：每次对话由 Runner 调用的
 * createSession / getSession / appendEvent 全部落到本地 l4d2.db，重启后会话历史与状态不丢。
 */
@Slf4j
@Service
public class SqliteSessionService implements BaseSessionService {

    @Autowired
    private IAiChatSessionRepository aiChatSessionRepository;

    @Autowired
    private IAiChatEventRepository aiChatEventRepository;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 创建会话并立即落库。
     *
     * <p>sessionId 为空时生成 UUID；显式传入且已存在（未删除）时按 ADK 语义抛 SessionException。
     * agentId 不在这里写（ADK 接口拿不到 agentId），由业务层创建会话时回填。
     */
    @Override
    public Single<Session> createSession(String appName, String userId,
                                         @Nullable ConcurrentMap<String, Object> state,
                                         @Nullable String sessionId) {
        Objects.requireNonNull(appName, "appName 不能为空");
        Objects.requireNonNull(userId, "userId 不能为空");

        return Single.fromCallable(() -> {
            String resolvedSessionId = Optional.ofNullable(sessionId)
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .orElseGet(() -> UUID.randomUUID().toString());

            ConcurrentMap<String, Object> initialState = state == null
                    ? new ConcurrentHashMap<>()
                    : new ConcurrentHashMap<>(state);

            try {
                if (aiChatSessionRepository.findById(resolvedSessionId) != null) {
                    throw new SessionException("会话已存在: " + resolvedSessionId);
                }
                long now = System.currentTimeMillis();
                AiChatSessionRecord record = AiChatSessionRecord.builder()
                        .sessionId(resolvedSessionId)
                        .appName(appName)
                        .userId(userId)
                        .stateJson(writeState(initialState))
                        .version(0)
                        .eventCount(0)
                        .lastMessageAt(now)
                        .createTime(LocalDateTime.now())
                        .updateTime(LocalDateTime.now())
                        .build();
                aiChatSessionRepository.create(record);
            } catch (SessionException e) {
                throw e;
            } catch (RuntimeException e) {
                log.error("创建会话落库失败 appName={} userId={} sessionId={}", appName, userId, resolvedSessionId, e);
                throw new SessionException("创建会话失败: " + e.getMessage(), e);
            }

            return Session.builder(resolvedSessionId)
                    .appName(appName)
                    .userId(userId)
                    .state(initialState)
                    .events(new ArrayList<>())
                    .lastUpdateTime(Instant.now())
                    .build();
        });
    }

    /**
     * 读取会话：从库里还原 state 与全量事件（事件按 seq 升序），再按 GetSessionConfig 过滤。
     *
     * <p>归属不匹配（appName / userId 对不上）或会话已逻辑删除时返回 Maybe.empty()，
     * Runner 会据此走「会话不存在」分支，避免越权读别人的会话。
     */
    @Override
    public Maybe<Session> getSession(String appName, String userId, String sessionId,
                                     Optional<GetSessionConfig> config) {
        Objects.requireNonNull(appName, "appName 不能为空");
        Objects.requireNonNull(userId, "userId 不能为空");
        Objects.requireNonNull(sessionId, "sessionId 不能为空");
        Objects.requireNonNull(config, "config 不能为空");

        return Maybe.fromCallable(() -> {
            AiChatSessionRecord record = aiChatSessionRepository.findById(sessionId);
            if (record == null
                    || !appName.equals(record.getAppName())
                    || !userId.equals(record.getUserId())) {
                return null;
            }
            List<Event> events = loadEvents(sessionId);
            if (config.isPresent()) {
                events = filterEvents(events, config.get());
            }
            return Session.builder(record.getSessionId())
                    .appName(record.getAppName())
                    .userId(record.getUserId())
                    .state(readState(record.getStateJson()))
                    .events(new ArrayList<>(events))
                    .lastUpdateTime(toInstant(record.getUpdateTime()))
                    .build();
        });
    }

    /**
     * 列出某用户在某 app 下的全部会话（不加载事件，按最近消息时间倒序）。
     */
    @Override
    public Single<ListSessionsResponse> listSessions(String appName, String userId) {
        Objects.requireNonNull(appName, "appName 不能为空");
        Objects.requireNonNull(userId, "userId 不能为空");

        return Single.fromCallable(() -> {
            List<AiChatSessionRecord> records = aiChatSessionRepository.listByAppAndUser(appName, userId);
            List<Session> sessions = new ArrayList<>(records.size());
            for (AiChatSessionRecord record : records) {
                sessions.add(Session.builder(record.getSessionId())
                        .appName(record.getAppName())
                        .userId(record.getUserId())
                        .state(readState(record.getStateJson()))
                        .events(new ArrayList<>())
                        .lastUpdateTime(toInstant(record.getUpdateTime()))
                        .build());
            }
            return ListSessionsResponse.builder().sessions(sessions).build();
        });
    }

    /**
     * 逻辑删除会话（deleted = 1）。事件行保留作审计/排障，不再对外可读。
     */
    @Override
    public Completable deleteSession(String appName, String userId, String sessionId) {
        Objects.requireNonNull(appName, "appName 不能为空");
        Objects.requireNonNull(userId, "userId 不能为空");
        Objects.requireNonNull(sessionId, "sessionId 不能为空");

        return Completable.fromAction(() -> {
            AiChatSessionRecord record = aiChatSessionRepository.findById(sessionId);
            if (record == null
                    || !appName.equals(record.getAppName())
                    || !userId.equals(record.getUserId())) {
                throw new SessionNotFoundException("会话不存在: " + sessionId);
            }
            aiChatSessionRepository.logicalDelete(sessionId);
        });
    }

    /**
     * 按 seq 顺序返回会话内的全部事件。
     */
    @Override
    public Single<ListEventsResponse> listEvents(String appName, String userId, String sessionId) {
        Objects.requireNonNull(appName, "appName 不能为空");
        Objects.requireNonNull(userId, "userId 不能为空");
        Objects.requireNonNull(sessionId, "sessionId 不能为空");

        return Single.fromCallable(() -> {
            AiChatSessionRecord record = aiChatSessionRepository.findById(sessionId);
            if (record == null
                    || !appName.equals(record.getAppName())
                    || !userId.equals(record.getUserId())) {
                throw new SessionNotFoundException("会话不存在: " + sessionId);
            }
            return ListEventsResponse.builder().events(loadEvents(sessionId)).build();
        });
    }

    /**
     * 追加事件——Runner 每产生一个事件都会调这里。
     *
     * <p>流程：
     * <ol>
     *   <li>partial=true 的流式增量事件不入库，直接原样返回；</li>
     *   <li>调父类默认实现：把 event.actions.stateDelta() 合并进 session.state()（忽略 temp: 前缀，
     *       State.REMOVED 删键）并把事件追加到 session.events()；</li>
     *   <li>再在同一事务内写 ai_chat_event 一行 + 乐观锁更新 ai_chat_session（state_json / version+1 /
     *       event_count+1 / last_message_at）；版本冲突时整体回滚并抛 SessionException。</li>
     * </ol>
     */
    @Override
    public Single<Event> appendEvent(Session session, Event event) {
        Objects.requireNonNull(session, "session 不能为空");
        Objects.requireNonNull(event, "event 不能为空");

        // 流式增量事件不写入历史，按 ADK 契约原样返回
        if (event.partial().orElse(false)) {
            return Single.just(event);
        }

        return Single.fromCallable(() -> {
            // 1) 内存 Session 先合并 stateDelta + 追加事件（temp: 前缀由父类自动忽略）
            BaseSessionService.super.appendEvent(session, event);

            // 2) 事件与会话状态原子落库
            String sessionId = session.id();
            AiChatSessionRecord record = aiChatSessionRepository.findById(sessionId);
            if (record == null) {
                throw new SessionNotFoundException("会话不存在，无法追加事件: " + sessionId);
            }

            String eventId = (event.id() == null || event.id().isBlank())
                    ? UUID.randomUUID().toString()
                    : event.id();
            long lastMessageAt = event.timestamp() > 0 ? event.timestamp() : System.currentTimeMillis();
            AiChatEventRecord eventRecord = AiChatEventRecord.builder()
                    .eventId(eventId)
                    .sessionId(sessionId)
                    .invocationId(event.invocationId())
                    .author(event.author())
                    .eventType(resolveEventType(event))
                    .contentText(extractContentText(event))
                    .eventJson(event.toJson())
                    .timestampMs(event.timestamp())
                    .build();

            try {
                aiChatSessionRepository.appendEventAndCasUpdate(
                        eventRecord, writeState(session.state()), record.getVersion(), lastMessageAt);
            } catch (RuntimeException e) {
                log.error("会话事件落库失败 sessionId={} eventId={}", sessionId, eventId, e);
                throw new SessionException("会话事件落库失败: " + e.getMessage(), e);
            }
            return event;
        });
    }

    // ------------------------------------------------------------------ 私有方法

    /** 读库并按 seq 升序还原事件列表；单条损坏直接报错，避免把半截上下文喂给模型。 */
    private List<Event> loadEvents(String sessionId) {
        List<AiChatEventRecord> rows = aiChatEventRepository.findAllBySessionId(sessionId);
        List<Event> events = new ArrayList<>(rows.size());
        for (AiChatEventRecord row : rows) {
            try {
                events.add(Event.fromJson(row.getEventJson()));
            } catch (Exception e) {
                log.error("解析会话事件 JSON 失败 sessionId={} seq={}", sessionId, row.getSeq(), e);
                throw new SessionException("解析会话事件失败(seq=" + row.getSeq() + "): " + e.getMessage(), e);
            }
        }
        return events;
    }

    /**
     * 按 GetSessionConfig 过滤事件：numRecentEvents 优先（取尾部 N 条），否则按 afterTimestamp 过滤
     * （保留 timestamp >= 阈值的事件）。与 InMemorySessionService 语义一致。
     */
    private List<Event> filterEvents(List<Event> events, GetSessionConfig config) {
        if (config.numRecentEvents().isPresent()) {
            int num = config.numRecentEvents().get();
            if (num >= 0 && events.size() > num) {
                return new ArrayList<>(events.subList(events.size() - num, events.size()));
            }
            return events;
        }
        if (config.afterTimestamp().isPresent()) {
            long threshold = config.afterTimestamp().get().toEpochMilli();
            List<Event> filtered = new ArrayList<>();
            for (Event e : events) {
                if (e.timestamp() >= threshold) {
                    filtered.add(e);
                }
            }
            return filtered;
        }
        return events;
    }

    /**
     * 投影列 event_type：便于 SQL 层直接筛选（压缩事件 / 工具调用 / 工具返回 / 用户消息 / 模型消息）。
     * 先判 compaction、工具调用/返回，最后才按 author 兜底。
     */
    private String resolveEventType(Event event) {
        EventActions actions = event.actions();
        if (actions != null && actions.compaction().isPresent()) {
            return "compaction";
        }
        if (!event.functionCalls().isEmpty()) {
            return "tool_call";
        }
        if (!event.functionResponses().isEmpty()) {
            return "tool_result";
        }
        if ("user".equals(event.author())) {
            return "user_message";
        }
        return "model_message";
    }

    /**
     * 投影列 content_text：抽出可读文本（不是还原事件的唯一来源，仅用于列表预览/搜索/排查）。
     * 文本 part 原样拼接（思考片段加 [思考] 前缀），工具调用/返回只记工具名，多模态二进制不展开。
     */
    private String extractContentText(Event event) {
        if (event.content().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Part part : event.content().get().parts().orElse(Collections.emptyList())) {
            if (part.text().isPresent()) {
                if (part.thought().orElse(false)) {
                    sb.append("[思考]");
                }
                sb.append(part.text().get());
            } else if (part.functionCall().isPresent()) {
                sb.append("[工具调用]").append(part.functionCall().get().name().orElse(""));
            } else if (part.functionResponse().isPresent()) {
                sb.append("[工具返回]").append(part.functionResponse().get().name().orElse(""));
            }
        }
        return sb.toString();
    }

    /** Session.state → JSON 字符串（拷贝成普通 HashMap，避免特殊 Map 实现被 Jackson 当成 Bean 序列化）。 */
    private String writeState(ConcurrentMap<String, Object> state) {
        try {
            Map<String, Object> plain = state == null ? Collections.emptyMap() : new HashMap<>(state);
            return objectMapper.writeValueAsString(plain);
        } catch (Exception e) {
            throw new SessionException("序列化会话状态失败: " + e.getMessage(), e);
        }
    }

    /** JSON 字符串 → 可变的 ConcurrentHashMap（Session.state 以它承载）。解析失败按空状态兜底并告警。 */
    private ConcurrentMap<String, Object> readState(String stateJson) {
        if (stateJson == null || stateJson.isBlank()) {
            return new ConcurrentHashMap<>();
        }
        try {
            Map<String, Object> map = objectMapper.readValue(stateJson, new TypeReference<Map<String, Object>>() {});
            return map == null ? new ConcurrentHashMap<>() : new ConcurrentHashMap<>(map);
        } catch (Exception e) {
            log.warn("解析会话 state_json 失败，按空状态处理: {}", e.getMessage());
            return new ConcurrentHashMap<>();
        }
    }

    /** LocalDateTime（本地时区）→ Instant。 */
    private Instant toInstant(@Nullable LocalDateTime time) {
        return time == null ? Instant.now() : time.atZone(ZoneId.systemDefault()).toInstant();
    }
}