package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：智能体会话事件仓储的 SQLite 实现，负责 PO ↔ 领域记录转换。
 * 所属层：infrastructure / adapter.repository。
 * 关键依赖：AiChatEventMapper、AiChatEventPO。
 * 数据流：SqliteSessionService / ChatSessionService → IAiChatEventRepository → 本类 → ai_chat_event 表。
 */

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import net.kick.bis.domain.agent.adapter.repository.IAiChatEventRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatEventRecord;
import net.kick.bis.infrastructure.dao.mapper.AiChatEventMapper;
import net.kick.bis.infrastructure.dao.po.AiChatEventPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能体会话事件仓储的 SQLite 实现。
 */
@Component
public class AiChatEventRepositoryImpl implements IAiChatEventRepository {

    @Autowired
    private AiChatEventMapper aiChatEventMapper;

    @Override
    public long append(AiChatEventRecord record) {
        if (record == null || record.getEventJson() == null) {
            throw new IllegalArgumentException("事件内容不能为空");
        }
        AiChatEventPO po = AiChatEventPO.builder()
                .eventId(record.getEventId())
                .sessionId(record.getSessionId())
                .invocationId(record.getInvocationId())
                .author(record.getAuthor())
                .eventType(record.getEventType())
                .contentText(record.getContentText())
                .eventJson(record.getEventJson())
                .timestampMs(record.getTimestampMs())
                .build();
        aiChatEventMapper.insert(po);
        Long seq = po.getSeq();
        if (seq == null) {
            throw new IllegalStateException("事件 seq 未回填，请检查 MyBatis-Plus 自增主键配置");
        }
        return seq;
    }

    @Override
    public List<AiChatEventRecord> findAllBySessionId(String sessionId) {
        List<AiChatEventPO> rows = aiChatEventMapper.selectList(
                new QueryWrapper<AiChatEventPO>()
                        .eq("session_id", sessionId)
                        .orderByAsc("seq"));
        return toRecords(rows);
    }

    @Override
    public List<AiChatEventRecord> findProjectionsBySessionId(String sessionId) {
        List<AiChatEventPO> rows = aiChatEventMapper.selectList(
                new QueryWrapper<AiChatEventPO>()
                        .select("seq", "event_id", "session_id", "invocation_id", "author",
                                "event_type", "content_text", "timestamp_ms", "create_time")
                        .eq("session_id", sessionId)
                        .orderByAsc("seq"));
        return toRecords(rows);
    }

    @Override
    public int findMaxSeq(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        return aiChatEventMapper.findMaxSeq(sessionId);
    }

    @Override
    public int findFirstUserMessageSeqAfter(String sessionId, int afterSeq) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        return aiChatEventMapper.findFirstUserMessageSeqAfter(sessionId, afterSeq);
    }

    private List<AiChatEventRecord> toRecords(List<AiChatEventPO> rows) {
        List<AiChatEventRecord> result = new ArrayList<>(rows.size());
        for (AiChatEventPO po : rows) {
            result.add(toRecord(po));
        }
        return result;
    }

    /** PO → 领域记录；投影查询时 eventJson 为 null */
    private AiChatEventRecord toRecord(AiChatEventPO po) {
        return AiChatEventRecord.builder()
                .seq(po.getSeq())
                .eventId(po.getEventId())
                .sessionId(po.getSessionId())
                .invocationId(po.getInvocationId())
                .author(po.getAuthor())
                .eventType(po.getEventType())
                .contentText(po.getContentText())
                .eventJson(po.getEventJson())
                .timestampMs(po.getTimestampMs())
                .createTime(po.getCreateTime())
                .build();
    }
}