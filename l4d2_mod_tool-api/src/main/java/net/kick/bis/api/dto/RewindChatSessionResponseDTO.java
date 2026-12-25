package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“回滚会话”接口（POST /api/v1/rewindChatSession）的响应数据。
 * 使用方：trigger 层 AgentServiceController#rewindChatSession 通过 AgentServiceDtoConverter 组装。
 */

import lombok.Data;

/**
 * 会话回滚结果。
 */
@Data
public class RewindChatSessionResponseDTO {

    /** 会话 ID */
    private String sessionId;

    /** 目标轮次的用户提问文本（编辑重发/重新生成时前端可直接回填输入框或重发） */
    private String userText;

    /** 被删除的事件数（ai_chat_event 物理删除） */
    private Integer removedEventCount;

    /** 被逻辑删除的轮次数（ai_chat_turn 标记删除） */
    private Integer removedTurnCount;

    /** 文件恢复结果（仅请求 restoreFiles=true 时返回） */
    private RewindFileRestoreDTO fileRestore;
}