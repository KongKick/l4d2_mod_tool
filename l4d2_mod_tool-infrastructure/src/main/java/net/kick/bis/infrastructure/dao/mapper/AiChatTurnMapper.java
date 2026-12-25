package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：ai_chat_turn 表的 MyBatis-Plus Mapper。
 * 所属层：infrastructure / dao.mapper。
 * 关键依赖：AiChatTurnPO、BaseMapper。
 * 数据流：AiChatTurnRepositoryImpl → 本接口 → ai_chat_turn 表。
 * 结构说明：新增用 BaseMapper.insert；结果回填写显式 SQL，避免 MyBatis-Plus 默认 updateById 在 native image 下的解析问题。
 */

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.AiChatTurnPO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 智能体对话轮次表 Mapper。
 */
@Mapper
public interface AiChatTurnMapper extends BaseMapper<AiChatTurnPO> {

    /**
     * 回填一轮对话的最终结果（正文、思考、状态、token、结束时间）。
     *
     * <p>只在 status 仍为 streaming 时更新（终态不可被覆盖），返回 0 表示已被其它线程终结或不存在。
     *
     * @param id               轮次 ID
     * @param userSeq          本轮用户消息事件 seq
     * @param lastSeq          本轮最后一条事件 seq
     * @param assistantText    助手正式回答全文
     * @param thinkingText     助手思考过程全文
     * @param status           终态：completed / failed / cancelled
     * @param errorMessage     失败原因（可为 null）
     * @param promptTokens     输入 token（可为 null）
     * @param completionTokens 输出 token（可为 null）
     * @param finishTime       结束时间
     * @param now              更新时间
     * @return 受影响行数；0 表示轮次已终结或不存在
     */
    @Update("""
            UPDATE ai_chat_turn
               SET user_seq = #{userSeq},
                   last_seq = #{lastSeq},
                   assistant_text = #{assistantText},
                   thinking_text = #{thinkingText},
                   status = #{status},
                   error_message = #{errorMessage},
                   prompt_tokens = #{promptTokens},
                   completion_tokens = #{completionTokens},
                   finish_time = #{finishTime},
                   update_time = #{now}
             WHERE id = #{id} AND status = 'streaming' AND deleted = 0
            """)
    int updateResult(@Param("id") String id,
                     @Param("userSeq") Integer userSeq,
                     @Param("lastSeq") Integer lastSeq,
                     @Param("assistantText") String assistantText,
                     @Param("thinkingText") String thinkingText,
                     @Param("status") String status,
                     @Param("errorMessage") String errorMessage,
                     @Param("promptTokens") Integer promptTokens,
                     @Param("completionTokens") Integer completionTokens,
                     @Param("finishTime") LocalDateTime finishTime,
                     @Param("now") LocalDateTime now);

    /**
     * 逻辑删除单条对话轮次（会话回滚时按 turnId 精确清理被丢弃的轮次投影）。
     *
     * <p>按 id 逐条删除而不是按 seq 阈值删除，是为了兼容极端情况：某轮在写入用户消息事件前就失败
     * （user_seq 为 null），按阈值可能漏删，按 id 则与调用方持有的轮次列表一一对应。
     *
     * @param id  轮次 ID
     * @param now 更新时间
     * @return 受影响行数；0 表示不存在或已删除
     */
    @Update("""
            UPDATE ai_chat_turn
               SET deleted = 1, update_time = #{now}
             WHERE id = #{id} AND deleted = 0
            """)
    int logicalDeleteById(@Param("id") String id, @Param("now") LocalDateTime now);

    /**
     * 启动补偿：把所有遗留的 streaming 轮次标记为 failed。
     *
     * <p>应用启动时不可能存在真正仍在生成的轮次，表里残留的 streaming 一定是上次进程被强杀/崩溃留下的，
     * 统一回填失败原因与结束时间，避免前端一直显示“生成中”。
     *
     * @param errorMessage 失败原因
     * @param now          结束/更新时间
     * @return 受影响行数（补偿的轮次数）
     */
    @Update("""
            UPDATE ai_chat_turn
               SET status = 'failed',
                   error_message = #{errorMessage},
                   finish_time = #{now},
                   update_time = #{now}
             WHERE status = 'streaming' AND deleted = 0
            """)
    int failAllStreaming(@Param("errorMessage") String errorMessage, @Param("now") LocalDateTime now);
}