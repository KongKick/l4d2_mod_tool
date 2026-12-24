package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：ai_chat_event 表的 MyBatis-Plus Mapper。
 * 所属层：infrastructure / dao.mapper。
 * 关键依赖：AiChatEventPO、BaseMapper。
 * 数据流：AiChatEventRepositoryImpl → 本接口 → ai_chat_event 表。
 * 结构说明：事件只追加不修改，当前只需要 BaseMapper 的 insert / selectList 能力。
 */

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.AiChatEventPO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 智能体会话事件表 Mapper。
 */
@Mapper
public interface AiChatEventMapper extends BaseMapper<AiChatEventPO> {

    /**
     * 查询某会话当前最大的事件 seq。
     *
     * @param sessionId 会话 ID
     * @return 最大 seq；会话没有任何事件时返回 0
     */
    @Select("SELECT COALESCE(MAX(seq), 0) FROM ai_chat_event WHERE session_id = #{sessionId}")
    int findMaxSeq(@Param("sessionId") String sessionId);

    /**
     * 查询某会话在指定 seq 之后的第一条用户消息事件 seq。
     *
     * <p>用于回合结束时精确定位“本轮”用户消息对应的事件：回合开始前记下当时的 maxSeq，
     * 结束后取 > maxSeq 的首条 user_message，避免并发或异常时误匹配到上一轮的记录。
     *
     * @param sessionId 会话 ID
     * @param afterSeq  回合开始前的最大 seq
     * @return 事件 seq；本轮没有写入用户消息事件时返回 0
     */
    @Select("""
            SELECT COALESCE(MIN(seq), 0) FROM ai_chat_event
             WHERE session_id = #{sessionId} AND event_type = 'user_message' AND seq > #{afterSeq}
            """)
    int findFirstUserMessageSeqAfter(@Param("sessionId") String sessionId, @Param("afterSeq") int afterSeq);

    /**
     * 物理删除某会话中 seq 大于指定值的事件（会话回滚/编辑重发/重新生成时截断历史）。
     *
     * <p>会话的上下文由事件顺序回放而来；删除后续事件等价于让模型“忘掉”被回滚的轮次。
     * 需与 AiChatSessionMapper#rewindState 处于同一事务中执行。
     *
     * @param sessionId  会话 ID
     * @param keepUpToSeq 保留的最大 seq（保留 seq ≤ 该值的事件；传 0 表示全部删除）
     * @return 实际删除的事件行数
     */
    @Delete("DELETE FROM ai_chat_event WHERE session_id = #{sessionId} AND seq > #{keepUpToSeq}")
    int deleteAfterSeq(@Param("sessionId") String sessionId, @Param("keepUpToSeq") int keepUpToSeq);
}