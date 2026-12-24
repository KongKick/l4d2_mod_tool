package net.kick.bis.infrastructure.dao.po;

import com.baomidou.mybatisplus.annotation.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_chat_event")
public class AiChatEventPO {

    @TableId(value = "seq", type = IdType.AUTO)
    private Long seq;

    /** ADK 事件 ID（event.id） **/
    private String eventId;

    /** 所属会话 ID（关联 ai_chat_session.session_id） **/
    private String sessionId;

    /** 所属 runAsync 调用 ID（同一次运行的事件同值） **/
    private String invocationId;

    /** 事件作者：user / model / 子 Agent 名 **/
    private String author;

    /** 事件类型：user_message / model_message / tool_call / tool_result / compaction / other **/
    private String eventType;

    /** 抽取出的可读文本（预览、搜索用） **/
    private String contentText;

    /** Event.toJson() 完整原始事件 **/
    private String eventJson;

    /** ADK 事件时间戳，epoch 毫秒 **/
    private Long timestampMs;

    /** 入库时间（ISO-8601） **/
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

}
