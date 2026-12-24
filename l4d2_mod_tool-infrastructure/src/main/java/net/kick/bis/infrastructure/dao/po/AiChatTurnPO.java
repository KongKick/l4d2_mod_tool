package net.kick.bis.infrastructure.dao.po;

/*
 * 文件职责：ai_chat_turn（智能体对话轮次表）的持久化对象。
 * 所属层：infrastructure / dao.po。
 * 数据流：轮次仓储 ↔ 本 PO ↔ ai_chat_turn 表。
 * 结构说明：create_time / update_time / deleted 复用 BasePO；一行 = 一次完整的“用户提问 → 助手回答”投影，
 *          由 ChatService 在流式回合开始/结束时写入，供会话历史列表回填前端消息。
 */

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 智能体对话轮次表（ai_chat_turn）的持久化对象。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_chat_turn")
public class AiChatTurnPO extends BasePO {

    /** 轮次 ID（UUID） */
    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    /** 所属会话 ID */
    private String sessionId;

    /** 本轮用户消息对应的事件 seq（回合结束时回填） */
    private Integer userSeq;

    /** 本轮最后一条事件 seq（回合结束时回填） */
    private Integer lastSeq;

    /** 用户输入文本 */
    private String userText;

    /** 助手正式回答全文（流式结束后回填） */
    private String assistantText;

    /** 助手思考过程全文（流式结束后回填） */
    private String thinkingText;

    /** 轮次状态：streaming / completed / failed / cancelled */
    private String status;

    /** 失败原因（status=failed 时有值） */
    private String errorMessage;

    /** 本轮开始前的会话状态快照 JSON（后续回滚/编辑重发时用于还原） */
    private String stateBeforeJson;

    /** 本轮输入 token 数（usageMetadata.promptTokenCount） */
    private Integer promptTokens;

    /** 本轮输出 token 数（usageMetadata.candidatesTokenCount） */
    private Integer completionTokens;

    /** 结束时间（进入终态时回填） */
    private LocalDateTime finishTime;
}