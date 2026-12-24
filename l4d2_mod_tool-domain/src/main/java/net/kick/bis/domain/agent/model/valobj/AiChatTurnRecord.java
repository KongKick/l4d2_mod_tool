package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：对话轮次领域记录——仓储层与领域层之间传递的一轮对话投影。
 * 所属领域：agent。
 * 数据来源/去向：ai_chat_turn 表 ↔ 本记录；由 infrastructure 层 AiChatTurnRepositoryImpl 完成 PO ↔ Record 转换。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 一轮对话（用户提问 → 助手回答）的投影记录。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatTurnRecord {

    /** 轮次 ID（UUID） */
    private String id;

    /** 所属会话 ID */
    private String sessionId;

    /** 本轮用户消息对应的事件 seq */
    private Integer userSeq;

    /** 本轮最后一条事件 seq */
    private Integer lastSeq;

    /** 用户输入文本 */
    private String userText;

    /** 助手正式回答全文 */
    private String assistantText;

    /** 助手思考过程全文 */
    private String thinkingText;

    /** 轮次状态：streaming / completed / failed / cancelled */
    private String status;

    /** 失败原因 */
    private String errorMessage;

    /** 本轮开始前的会话状态快照 JSON */
    private String stateBeforeJson;

    /** 输入 token 数 */
    private Integer promptTokens;

    /** 输出 token 数 */
    private Integer completionTokens;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;

    /** 结束时间 */
    private LocalDateTime finishTime;
}