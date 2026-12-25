package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载按会话 ID 查询会话内容的请求体（POST /api/v1/listSessionTurns）。
 * 使用方：trigger 层 AgentServiceController#listSessionTurns。
 */

import lombok.Data;

/**
 * 按会话 ID 查询的请求体（带 userId 归属校验）。
 */
@Data
public class ChatSessionIdRequestDTO {

    /** 会话 ID，必填 */
    private String sessionId;

    /** 用户 ID，必填（服务端校验会话归属，防止越权读取历史） */
    private String userId;
}