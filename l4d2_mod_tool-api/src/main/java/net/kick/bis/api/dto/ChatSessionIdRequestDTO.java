package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载只含 sessionId 的会话操作请求体（POST /api/v1/listSessionTurns）。
 * 使用方：trigger 层 AgentServiceController#listSessionTurns。
 */

import lombok.Data;

/**
 * 按会话 ID 查询的请求体。
 */
@Data
public class ChatSessionIdRequestDTO {

    /** 会话 ID，必填 */
    private String sessionId;
}