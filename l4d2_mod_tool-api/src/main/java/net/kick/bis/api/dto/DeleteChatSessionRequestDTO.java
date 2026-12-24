package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“删除会话”接口（POST /api/v1/deleteChatSession）的请求体。
 * 使用方：trigger 层 AgentServiceController#deleteChatSession。
 */

import lombok.Data;

/**
 * 逻辑删除会话请求（需带 userId 做归属校验）。
 */
@Data
public class DeleteChatSessionRequestDTO {

    /** 会话 ID，必填 */
    private String sessionId;

    /** 用户标识，必填（需与会话归属一致） */
    private String userId;
}