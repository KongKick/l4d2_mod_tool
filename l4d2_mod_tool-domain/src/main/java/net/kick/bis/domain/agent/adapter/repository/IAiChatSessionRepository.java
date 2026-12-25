package net.kick.bis.domain.agent.adapter.repository;

/*
 * 文件职责：智能体会话仓储端口——读写 ai_chat_session 表。
 * 所属领域：agent。
 * 关键依赖：AiChatSessionRecord。
 * 被谁调用：SqliteSessionService（ADK BaseSessionService 的 SQLite 实现）、ChatSessionService。
 * 数据来源/去向：SQLite ai_chat_session 表 ↔ AiChatSessionRecord；由 infrastructure 层实现。
 */

import net.kick.bis.domain.agent.model.valobj.AiChatEventRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatRewindResult;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;

import java.util.List;

/**
 * 智能体会话仓储端口。
 */
public interface IAiChatSessionRepository {

    /**
     * 新增一条会话。
     *
     * @param record 会话记录（sessionId 必填；version / eventCount 为空时按 0 处理）
     * 副作用：向 ai_chat_session 表插入一行；sessionId 重复时抛运行时异常
     */
    void create(AiChatSessionRecord record);

    /**
     * 按会话 ID 查询未删除的会话。
     *
     * @param sessionId 会话 ID
     * @return 会话记录；不存在或已逻辑删除时返回 null
     * 副作用：只读 ai_chat_session 表
     */
    AiChatSessionRecord findById(String sessionId);

    /**
     * 查询某应用下某用户的全部未删除会话，按最后消息时间倒序。
     *
     * @param appName ADK 应用名
     * @param userId  用户标识
     * @return 会话记录列表；没有时返回空列表
     * 副作用：只读 ai_chat_session 表
     */
    List<AiChatSessionRecord> listByAppAndUser(String appName, String userId);

    /**
     * 乐观锁更新会话状态并累加事件计数。
     *
     * <p>只有 version 等于 expectedVersion 且会话未删除时才更新；成功后 version + 1、event_count + 1。
     *
     * @param sessionId       会话 ID
     * @param stateJson       更新后的 Session.state JSON
     * @param expectedVersion 更新前读到的版本号
     * @param lastMessageAt   最后消息时间（epoch 毫秒）
     * @return true 表示更新成功；false 表示版本冲突或会话不存在/已删除
     * 副作用：更新 ai_chat_session 表一行
     */
    boolean casUpdateState(String sessionId, String stateJson, int expectedVersion, Long lastMessageAt);

    /**
     * 会话聚合的原子落库：插入事件行 + 乐观锁更新会话状态与计数（同一事务）。
     *
     * <p>ADK 的 Session 聚合包含 Events；此处把「追加事件」与「更新会话 state/version/event_count」
     * 收敛到同一事务，任一步失败整体回滚，避免事件表与会话表不一致。
     *
     * @param event           待追加的事件记录（eventJson 必填）
     * @param stateJson       合并 stateDelta 后的 Session.state JSON
     * @param expectedVersion 追加前读到的会话 version
     * @param lastMessageAt   最后消息时间（epoch 毫秒）
     * @return 写入后的事件 seq
     * @throws IllegalStateException 版本冲突（乐观锁 CAS 未命中）时抛出，事务回滚，事件不落库
     * 副作用：向 ai_chat_event 插入一行并更新 ai_chat_session 一行
     */
    long appendEventAndCasUpdate(AiChatEventRecord event, String stateJson, int expectedVersion, Long lastMessageAt);

    /**
     * 按会话 ID 逻辑删除会话。
     *
     * @param sessionId 会话 ID
     * @return true 表示确实删除了一条未删除的会话；不存在或已删除返回 false
     * 副作用：更新 ai_chat_session 表一行的 deleted / update_time
     */
    boolean logicalDelete(String sessionId);

    /**
     * 绑定会话归属的智能体 ID（ADK createSession 拿不到业务 agentId，由领域层创建后回填）。
     *
     * @param sessionId 会话 ID
     * @param agentId   智能体 ID
     * @return true 表示绑定成功；false 表示会话不存在或已删除
     * 副作用：更新 ai_chat_session 表一行的 agent_id / update_time
     */
    boolean bindAgentId(String sessionId, String agentId);

    /**
     * 查询某智能体下某用户的会话列表（只返回已有消息的会话），按最后消息时间倒序。
     *
     * @param agentId 智能体 ID
     * @param userId  用户标识
     * @return 会话记录列表；没有时返回空列表
     * 副作用：只读 ai_chat_session 表
     */
    List<AiChatSessionRecord> listByAgentAndUser(String agentId, String userId);

    /**
     * 重命名会话标题。
     *
     * @param sessionId 会话 ID
     * @param title     新标题
     * @return true 表示修改成功；false 表示会话不存在或已删除
     * 副作用：更新 ai_chat_session 表一行的 title / update_time
     */
    boolean renameTitle(String sessionId, String title);

    /**
     * 仅在标题为空时自动填入默认标题（取首条用户消息前若干字）。
     *
     * @param sessionId 会话 ID
     * @param title     自动标题
     * @return true 表示本次写入成功；false 表示已有标题或会话不存在
     * 副作用：更新 ai_chat_session 表一行的 title
     */
    boolean fillTitleIfBlank(String sessionId, String title);

    /**
     * 仅当当前标题等于 expectedTitle 时清空标题（用于首轮被编辑/重新生成后让下次发送重新生成标题）。
     *
     * @param sessionId     会话 ID
     * @param expectedTitle 期望匹配的当前标题（自动生成标题）
     * @return true 表示已清空；false 表示标题不匹配（可能被手动重命名）或会话不存在/已删除
     * 副作用：更新 ai_chat_session 表一行的 title / update_time
     */
    boolean clearTitleIfMatches(String sessionId, String expectedTitle);

    /**
     * 会话回滚的原子落库（同一事务）：截断事件 → 清理被丢弃的轮次 → 回退会话状态并按 CAS 递增版本。
     *
     * <p>三步必须原子：任何一步失败整体回滚，避免出现“事件删了但状态没退”或“轮次还在但事件没了”。
     *
     * @param sessionId       会话 ID
     * @param keepUpToSeq     保留的最大事件 seq（删除 seq > 该值的事件；传 0 表示全部删除）
     * @param stateJson       回退后的 Session.state JSON
     * @param expectedVersion 回滚前读到的会话 version
     * @param deleteTurnIds   需要逻辑删除的轮次 ID 列表（可为空列表）
     * @return 实际删除的事件数与被逻辑删除的轮次数
     * @throws IllegalStateException 版本冲突（CAS 未命中）时抛出，事务回滚
     * 副作用：删除 ai_chat_event 行、逻辑删除 ai_chat_turn 行、更新 ai_chat_session 一行
     */
    AiChatRewindResult rewind(String sessionId, int keepUpToSeq, String stateJson, int expectedVersion,
                              List<String> deleteTurnIds);
}