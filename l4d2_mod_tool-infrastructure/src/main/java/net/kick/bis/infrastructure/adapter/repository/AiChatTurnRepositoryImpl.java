package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：对话轮次仓储的 SQLite 实现，负责 PO ↔ 领域记录转换。
 * 所属层：infrastructure / adapter.repository。
 * 关键依赖：AiChatTurnMapper、AiChatTurnPO。
 * 数据流：ChatService → IAiChatTurnRepository → 本类 → ai_chat_turn 表。
 */

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import net.kick.bis.domain.agent.adapter.repository.IAiChatTurnRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatTurnRecord;
import net.kick.bis.infrastructure.dao.mapper.AiChatTurnMapper;
import net.kick.bis.infrastructure.dao.po.AiChatTurnPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 对话轮次仓储的 SQLite 实现。
 */
@Component
public class AiChatTurnRepositoryImpl implements IAiChatTurnRepository {

    @Autowired
    private AiChatTurnMapper aiChatTurnMapper;

    @Override
    public void create(AiChatTurnRecord record) {
        if (record == null || record.getId() == null || record.getId().isBlank()) {
            throw new IllegalArgumentException("轮次 ID 不能为空");
        }
        AiChatTurnPO po = AiChatTurnPO.builder()
                .id(record.getId())
                .sessionId(record.getSessionId())
                .userSeq(record.getUserSeq())
                .lastSeq(record.getLastSeq())
                .userText(record.getUserText())
                .assistantText(record.getAssistantText())
                .thinkingText(record.getThinkingText())
                .status(record.getStatus())
                .errorMessage(record.getErrorMessage())
                .stateBeforeJson(record.getStateBeforeJson())
                .promptTokens(record.getPromptTokens())
                .completionTokens(record.getCompletionTokens())
                .finishTime(record.getFinishTime())
                .build();
        aiChatTurnMapper.insert(po);
    }

    @Override
    public boolean updateResult(AiChatTurnRecord record) {
        if (record == null || record.getId() == null || record.getId().isBlank()) {
            return false;
        }
        return aiChatTurnMapper.updateResult(
                record.getId(),
                record.getUserSeq(),
                record.getLastSeq(),
                record.getAssistantText(),
                record.getThinkingText(),
                record.getStatus(),
                record.getErrorMessage(),
                record.getPromptTokens(),
                record.getCompletionTokens(),
                record.getFinishTime(),
                LocalDateTime.now()) > 0;
    }

    @Override
    public List<AiChatTurnRecord> listBySessionId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return new ArrayList<>();
        }
        // 同一毫秒内连续插入两轮时 create_time 可能相同，追加 rowid 作为稳定的先后顺序
        List<AiChatTurnPO> rows = aiChatTurnMapper.selectList(
                new QueryWrapper<AiChatTurnPO>()
                        .eq("session_id", sessionId)
                        .orderByAsc("create_time", "rowid"));
        List<AiChatTurnRecord> result = new ArrayList<>(rows.size());
        for (AiChatTurnPO po : rows) {
            result.add(toRecord(po));
        }
        return result;
    }

    @Override
    public int failStaleStreamingTurns(String errorMessage) {
        return aiChatTurnMapper.failAllStreaming(errorMessage, LocalDateTime.now());
    }

    /** PO → 领域记录 */
    private AiChatTurnRecord toRecord(AiChatTurnPO po) {
        return AiChatTurnRecord.builder()
                .id(po.getId())
                .sessionId(po.getSessionId())
                .userSeq(po.getUserSeq())
                .lastSeq(po.getLastSeq())
                .userText(po.getUserText())
                .assistantText(po.getAssistantText())
                .thinkingText(po.getThinkingText())
                .status(po.getStatus())
                .errorMessage(po.getErrorMessage())
                .stateBeforeJson(po.getStateBeforeJson())
                .promptTokens(po.getPromptTokens())
                .completionTokens(po.getCompletionTokens())
                .createTime(po.getCreateTime())
                .updateTime(po.getUpdateTime())
                .finishTime(po.getFinishTime())
                .build();
    }
}