package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“回滚会话”接口（POST /api/v1/rewindChatSession）的请求体。
 * 使用方：trigger 层 AgentServiceController#rewindChatSession。
 */

import lombok.Data;

/**
 * 会话回滚请求：指定会话、目标轮次与回滚模式。
 */
@Data
public class RewindChatSessionRequestDTO {

    /** 会话 ID，必填 */
    private String sessionId;

    /** 用户标识，必填（需与会话归属一致） */
    private String userId;

    /** 目标轮次 ID，必填（来自 listSessionTurns 返回的 turnId） */
    private String turnId;

    /** 回滚模式，必填：edit=编辑重发（截断到该轮之前）/ regenerate=重新生成（同 edit）/ rollbackTo=保留该轮及之前 */
    private String mode;

    /** 是否同时按写前快照恢复被删除轮次产生的本地文件副作用，默认 false（只回滚对话层） */
    private Boolean restoreFiles;
}