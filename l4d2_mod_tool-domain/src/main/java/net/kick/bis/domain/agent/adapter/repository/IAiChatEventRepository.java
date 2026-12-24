package net.kick.bis.domain.agent.adapter.repository;

/*
 * 文件职责：智能体会话事件仓储端口——读写 ai_chat_event 表。
 * 所属领域：agent。
 * 关键依赖：AiChatEventRecord。
 * 被谁调用：SqliteSessionService（ADK BaseSessionService 的 SQLite 实现）、ChatSessionService。
 * 数据来源/去向：SQLite ai_chat_event 表 ↔ AiChatEventRecord；由 infrastructure 层实现。
 * 结构说明：事件只追加不修改；列表查询有全量（含 event_json）与投影（不含 event_json）两种。
 */

import net.kick.bis.domain.agent.model.valobj.AiChatEventRecord;

import java.util.List;

/**
 * 智能体会话事件仓储端口。
 */
public interface IAiChatEventRepository {

    /**
     * 追加一条事件。
     *
     * @param record 事件记录（eventJson 必填）
     * @return 写入后的自增 seq（排序依据）
     * 副作用：向 ai_chat_event 表插入一行
     */
    long append(AiChatEventRecord record);

    /**
     * 按会话 ID 查询全部事件（含 event_json 全量列），按 seq 升序。
     *
     * @param sessionId 会话 ID
     * @return 事件记录列表；没有时返回空列表
     * 副作用：只读 ai_chat_event 表
     */
    List<AiChatEventRecord> findAllBySessionId(String sessionId);

    /**
     * 按会话 ID 查询事件投影列表（不查 event_json 列），按 seq 升序。
     *
     * <p>用于会话预览、消息列表等不需要原始事件 JSON 的场景，避免把大字段整批拉进内存。
     * 返回的 AiChatEventRecord 中 eventJson 为 null。
     *
     * @param sessionId 会话 ID
     * @return 事件投影列表；没有时返回空列表
     * 副作用：只读 ai_chat_event 表
     */
    List<AiChatEventRecord> findProjectionsBySessionId(String sessionId);

    /**
     * 查询某会话当前最大的事件 seq。
     *
     * @param sessionId 会话 ID
     * @return 最大 seq；会话没有任何事件时返回 0
     * 副作用：只读 ai_chat_event 表
     */
    int findMaxSeq(String sessionId);

    /**
     * 查询某会话在指定 seq 之后的第一条用户消息事件 seq。
     *
     * @param sessionId 会话 ID
     * @param afterSeq  回合开始前的最大 seq
     * @return 事件 seq；本轮没有写入用户消息事件时返回 0
     * 副作用：只读 ai_chat_event 表（命中 idx_ai_chat_event_session 索引）
     */
    int findFirstUserMessageSeqAfter(String sessionId, int afterSeq);
}