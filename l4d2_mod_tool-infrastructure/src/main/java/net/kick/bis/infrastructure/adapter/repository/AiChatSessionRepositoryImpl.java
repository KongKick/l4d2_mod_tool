package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：智能体会话仓储的 SQLite 实现，负责 PO ↔ 领域记录转换。
 * 所属层：infrastructure / adapter.repository。
 * 关键依赖：AiChatSessionMapper、AiChatSessionPO。
 * 数据流：SqliteSessionService / ChatSessionService → IAiChatSessionRepository → 本类 → ai_chat_session 表。
 */

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import net.kick.bis.domain.agent.adapter.repository.IAiChatSessionRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatEventRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatRewindResult;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import net.kick.bis.infrastructure.dao.mapper.AiChatEventMapper;
import net.kick.bis.infrastructure.dao.mapper.AiChatSessionMapper;
import net.kick.bis.infrastructure.dao.mapper.AiChatTurnMapper;
import net.kick.bis.infrastructure.dao.po.AiChatEventPO;
import net.kick.bis.infrastructure.dao.po.AiChatSessionPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 智能体会话仓储的 SQLite 实现。
 */
@Component
public class AiChatSessionRepositoryImpl implements IAiChatSessionRepository {

    @Autowired
    private AiChatSessionMapper aiChatSessionMapper;

    @Autowired
    private AiChatEventMapper aiChatEventMapper;

    @Autowired
    private AiChatTurnMapper aiChatTurnMapper;

    @Override
    public void create(AiChatSessionRecord record) {
        if (record == null || record.getSessionId() == null || record.getSessionId().isBlank()) {
            throw new IllegalArgumentException("会话 ID 不能为空");
        }
        AiChatSessionPO po = AiChatSessionPO.builder()
                .sessionId(record.getSessionId())
                .agentId(record.getAgentId())
                .appName(record.getAppName())
                .userId(record.getUserId())
                .title(record.getTitle())
                .stateJson(record.getStateJson())
                .version(record.getVersion() == null ? 0 : record.getVersion())
                .eventCount(record.getEventCount() == null ? 0 : record.getEventCount())
                .lastMessageAt(record.getLastMessageAt())
                .build();
        aiChatSessionMapper.insert(po);
    }

    @Override
    public AiChatSessionRecord findById(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        AiChatSessionPO po = aiChatSessionMapper.selectById(sessionId);
        if (po == null || Boolean.TRUE.equals(po.getDeleted())) {
            return null;
        }
        return toRecord(po);
    }

    @Override
    public List<AiChatSessionRecord> listByAppAndUser(String appName, String userId) {
        List<AiChatSessionPO> rows = aiChatSessionMapper.selectList(
                new QueryWrapper<AiChatSessionPO>()
                        .eq("app_name", appName)
                        .eq("user_id", userId)
                        .orderByDesc("last_message_at"));
        List<AiChatSessionRecord> result = new ArrayList<>(rows.size());
        for (AiChatSessionPO po : rows) {
            result.add(toRecord(po));
        }
        return result;
    }

    @Override
    public boolean casUpdateState(String sessionId, String stateJson, int expectedVersion, Long lastMessageAt) {
        return aiChatSessionMapper.casUpdateState(
                sessionId, stateJson, expectedVersion, lastMessageAt, LocalDateTime.now()) > 0;
    }

    /**
     * 会话聚合原子落库：insert 事件 → CAS 更新会话状态，两步同处一个 Spring 事务。
     * CAS 未命中说明并发写冲突，抛异常触发回滚（已插入的事件行一并撤销），由上层包装成 SessionException。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public long appendEventAndCasUpdate(AiChatEventRecord event, String stateJson, int expectedVersion, Long lastMessageAt) {
        if (event == null || event.getEventJson() == null || event.getEventJson().isBlank()) {
            throw new IllegalArgumentException("事件内容不能为空");
        }
        AiChatEventPO eventPo = AiChatEventPO.builder()
                .eventId(event.getEventId())
                .sessionId(event.getSessionId())
                .invocationId(event.getInvocationId())
                .author(event.getAuthor())
                .eventType(event.getEventType())
                .contentText(event.getContentText())
                .eventJson(event.getEventJson())
                .timestampMs(event.getTimestampMs())
                .build();
        aiChatEventMapper.insert(eventPo);
        Long seq = eventPo.getSeq();
        if (seq == null) {
            throw new IllegalStateException("事件 seq 未回填，自增主键插入异常");
        }
        int updated = aiChatSessionMapper.casUpdateState(
                event.getSessionId(), stateJson, expectedVersion, lastMessageAt, LocalDateTime.now());
        if (updated == 0) {
            throw new IllegalStateException(
                    "会话状态更新冲突（expectedVersion=" + expectedVersion + "，sessionId=" + event.getSessionId() + "）");
        }
        return seq;
    }

    @Override
    public boolean logicalDelete(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        return aiChatSessionMapper.logicalDelete(sessionId, LocalDateTime.now()) > 0;
    }

    @Override
    public boolean bindAgentId(String sessionId, String agentId) {
        if (sessionId == null || sessionId.isBlank() || agentId == null || agentId.isBlank()) {
            return false;
        }
        return aiChatSessionMapper.bindAgentId(sessionId, agentId, LocalDateTime.now()) > 0;
    }

    @Override
    public List<AiChatSessionRecord> listByAgentAndUser(String agentId, String userId) {
        List<AiChatSessionPO> rows = aiChatSessionMapper.selectList(
                new QueryWrapper<AiChatSessionPO>()
                        .eq("agent_id", agentId)
                        .eq("user_id", userId)
                        .gt("event_count", 0)
                        .orderByDesc("last_message_at"));
        List<AiChatSessionRecord> result = new ArrayList<>(rows.size());
        for (AiChatSessionPO po : rows) {
            result.add(toRecord(po));
        }
        return result;
    }

    @Override
    public boolean renameTitle(String sessionId, String title) {
        if (sessionId == null || sessionId.isBlank() || title == null || title.isBlank()) {
            return false;
        }
        return aiChatSessionMapper.updateTitle(sessionId, title.trim(), LocalDateTime.now()) > 0;
    }

    @Override
    public boolean fillTitleIfBlank(String sessionId, String title) {
        if (sessionId == null || sessionId.isBlank() || title == null || title.isBlank()) {
            return false;
        }
        return aiChatSessionMapper.fillTitleIfBlank(sessionId, title) > 0;
    }

    @Override
    public boolean clearTitleIfMatches(String sessionId, String expectedTitle) {
        if (sessionId == null || sessionId.isBlank() || expectedTitle == null || expectedTitle.isBlank()) {
            return false;
        }
        return aiChatSessionMapper.clearTitleIfMatches(sessionId, expectedTitle, LocalDateTime.now()) > 0;
    }

    /**
     * 会话回滚原子落库：删事件 → 逻辑删轮次 → CAS 回退会话状态。
     * 任一步失败（含版本冲突抛 IllegalStateException）整个 Spring 事务回滚。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiChatRewindResult rewind(String sessionId, int keepUpToSeq, String stateJson, int expectedVersion,
                                     List<String> deleteTurnIds) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("会话 ID 不能为空");
        }
        int removedEvents = aiChatEventMapper.deleteAfterSeq(sessionId, keepUpToSeq);
        int removedTurns = 0;
        if (deleteTurnIds != null) {
            LocalDateTime now = LocalDateTime.now();
            for (String turnId : deleteTurnIds) {
                if (turnId != null && !turnId.isBlank()) {
                    removedTurns += aiChatTurnMapper.logicalDeleteById(turnId, now);
                }
            }
        }
        int updated = aiChatSessionMapper.rewindState(sessionId, stateJson, expectedVersion, LocalDateTime.now());
        if (updated == 0) {
            throw new IllegalStateException(
                    "会话回滚失败：版本冲突（expectedVersion=" + expectedVersion + "，sessionId=" + sessionId + "）");
        }
        return AiChatRewindResult.builder()
                .removedEventCount(removedEvents)
                .removedTurnCount(removedTurns)
                .build();
    }

    /** PO → 领域记录 */
    private AiChatSessionRecord toRecord(AiChatSessionPO po) {
        return AiChatSessionRecord.builder()
                .sessionId(po.getSessionId())
                .agentId(po.getAgentId())
                .appName(po.getAppName())
                .userId(po.getUserId())
                .title(po.getTitle())
                .stateJson(po.getStateJson())
                .version(po.getVersion() == null ? 0 : po.getVersion())
                .eventCount(po.getEventCount() == null ? 0 : po.getEventCount())
                .lastMessageAt(po.getLastMessageAt())
                .createTime(po.getCreateTime())
                .updateTime(po.getUpdateTime())
                .build();
    }
}