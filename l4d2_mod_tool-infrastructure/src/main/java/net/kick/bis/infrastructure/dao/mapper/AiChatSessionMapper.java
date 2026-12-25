package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：ai_chat_session 表的 MyBatis-Plus Mapper。
 * 所属层：infrastructure / dao.mapper。
 * 关键依赖：AiChatSessionPO、BaseMapper。
 * 数据流：AiChatSessionRepositoryImpl → 本接口 → ai_chat_session 表。
 */

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.AiChatSessionPO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 智能体会话表 Mapper。
 *
 * <p>状态更新与逻辑删除写显式 SQL（与项目其它仓储一致，避免 MyBatis-Plus 默认方法在 native image 下解析问题）；
 * 状态更新带 version 乐观锁条件，返回 0 表示版本冲突。
 */
@Mapper
public interface AiChatSessionMapper extends BaseMapper<AiChatSessionPO> {

    /**
     * 乐观锁更新会话状态并累加事件计数。
     *
     * <p>只有 version 与期望值一致且会话未删除时才更新成功；成功后 version + 1、event_count + 1。
     *
     * @param sessionId       会话 ID
     * @param stateJson       更新后的 Session.state JSON
     * @param expectedVersion 更新前读到的版本号
     * @param lastMessageAt   最后消息时间（epoch 毫秒）
     * @param now             更新时间
     * @return 受影响行数；0 表示版本冲突或会话不存在/已删除
     */
    @Update("""
            UPDATE ai_chat_session
               SET state_json = #{stateJson},
                   version = version + 1,
                   event_count = event_count + 1,
                   last_message_at = #{lastMessageAt},
                   update_time = #{now}
             WHERE session_id = #{sessionId} AND version = #{expectedVersion} AND deleted = 0
            """)
    int casUpdateState(@Param("sessionId") String sessionId,
                       @Param("stateJson") String stateJson,
                       @Param("expectedVersion") Integer expectedVersion,
                       @Param("lastMessageAt") Long lastMessageAt,
                       @Param("now") LocalDateTime now);

    /**
     * 逻辑删除一条未删除的会话。
     *
     * @param sessionId 会话 ID
     * @param now       更新时间
     * @return 受影响行数；0 表示不存在或已删除
     */
    @Update("""
            UPDATE ai_chat_session
               SET deleted = 1, update_time = #{now}
             WHERE session_id = #{sessionId} AND deleted = 0
            """)
    int logicalDelete(@Param("sessionId") String sessionId, @Param("now") LocalDateTime now);

    /**
     * 回填会话归属的智能体 ID。
     *
     * <p>ADK 的 createSession 只带 appName/userId，拿不到业务侧的 agentId，
     * 因此由领域层创建会话后单独绑定，供按智能体查询会话列表使用。
     *
     * @param sessionId 会话 ID
     * @param agentId   智能体 ID
     * @param now       更新时间
     * @return 受影响行数；0 表示会话不存在或已删除
     */
    @Update("""
            UPDATE ai_chat_session
               SET agent_id = #{agentId}, update_time = #{now}
             WHERE session_id = #{sessionId} AND deleted = 0
            """)
    int bindAgentId(@Param("sessionId") String sessionId, @Param("agentId") String agentId, @Param("now") LocalDateTime now);

    /**
     * 修改会话标题（重命名）。
     *
     * @param sessionId 会话 ID
     * @param title     新标题
     * @param now       更新时间
     * @return 受影响行数；0 表示会话不存在或已删除
     */
    @Update("""
            UPDATE ai_chat_session
               SET title = #{title}, update_time = #{now}
             WHERE session_id = #{sessionId} AND deleted = 0
            """)
    int updateTitle(@Param("sessionId") String sessionId, @Param("title") String title, @Param("now") LocalDateTime now);

    /**
     * 仅在标题为空时自动填入默认标题（由首条用户消息生成）。
     *
     * <p>WHERE 条件里带 title IS NULL / title = ''，保证并发下不会覆盖用户手动改过的标题；
     * 同时不改 update_time，避免自动标题影响“最近更新”排序。
     *
     * @param sessionId 会话 ID
     * @param title     自动标题
     * @return 受影响行数；0 表示已有标题或会话不存在
     */
    @Update("""
            UPDATE ai_chat_session
               SET title = #{title}
             WHERE session_id = #{sessionId} AND deleted = 0 AND (title IS NULL OR title = '')
            """)
    int fillTitleIfBlank(@Param("sessionId") String sessionId, @Param("title") String title);

    /**
     * 仅当当前标题仍等于 expectedTitle（自动生成标题）时清空标题，供首轮被编辑/重生成后重新生成标题。
     *
     * <p>如果用户手动重命名过（标题不再等于自动标题），则保持不变，避免覆盖用户自定义标题。
     *
     * @param sessionId     会话 ID
     * @param expectedTitle 期望匹配的当前标题（自动生成标题）
     * @param now           更新时间
     * @return 受影响行数；0 表示标题已被修改、会话不存在或已删除
     */
    @Update("""
            UPDATE ai_chat_session
               SET title = NULL, update_time = #{now}
             WHERE session_id = #{sessionId} AND deleted = 0 AND title = #{expectedTitle}
            """)
    int clearTitleIfMatches(@Param("sessionId") String sessionId,
                            @Param("expectedTitle") String expectedTitle,
                            @Param("now") LocalDateTime now);

    /**
     * 会话回滚：回退状态快照并重算事件计数与最后消息时间（带 version 乐观锁）。
     *
     * <p>调用前须已在同一事务内删除被截断的事件；event_count 与 last_message_at 从 ai_chat_event
     * 现算，保证与剩余事件严格一致。version + 1 防止并发写（生成/另一路回滚）与本操作交错。
     *
     * @param sessionId       会话 ID
     * @param stateJson       回退后的 Session.state JSON
     * @param expectedVersion 回滚前读到的 version
     * @param now             更新时间
     * @return 受影响行数；0 表示版本冲突或会话不存在/已删除
     */
    @Update("""
            UPDATE ai_chat_session
               SET state_json = #{stateJson},
                   version = version + 1,
                   event_count = (SELECT COUNT(*) FROM ai_chat_event WHERE session_id = #{sessionId}),
                   last_message_at = (SELECT MAX(timestamp_ms) FROM ai_chat_event WHERE session_id = #{sessionId}),
                   update_time = #{now}
             WHERE session_id = #{sessionId} AND version = #{expectedVersion} AND deleted = 0
            """)
    int rewindState(@Param("sessionId") String sessionId,
                    @Param("stateJson") String stateJson,
                    @Param("expectedVersion") Integer expectedVersion,
                    @Param("now") LocalDateTime now);
}