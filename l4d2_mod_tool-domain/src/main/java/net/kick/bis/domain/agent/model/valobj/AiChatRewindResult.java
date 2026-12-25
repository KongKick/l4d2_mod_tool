package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：会话回滚结果记录——承载一次回滚实际删掉了多少事件/轮次以及目标轮次的用户提问文本。
 * 所属领域：agent。
 * 数据来源/去向：infrastructure 层仓储 rewind 方法生成，ChatService 原样透传给 trigger 层组装响应 DTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 会话回滚（编辑重发 / 重新生成 / 回滚到此）的执行结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatRewindResult {

    /** 被删除的事件数（ai_chat_event 物理删除行数） */
    private Integer removedEventCount;

    /** 被逻辑删除的轮次数（ai_chat_turn 标记 deleted=1 行数） */
    private Integer removedTurnCount;

    /** 目标轮次的用户提问文本（编辑重发/重新生成时前端可直接复用） */
    private String userText;

    /** 本次回滚的文件恢复结果（仅 restoreFiles=true 时有值） */
    private AiChatFileRestoreResult fileRestore;
}