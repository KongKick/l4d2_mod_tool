package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“查询会话列表”接口（POST /api/v1/listChatSessions）的请求体。
 * 使用方：trigger 层 AgentServiceController#listChatSessions。
 */

import lombok.Data;

/**
 * 查询会话列表请求：按智能体 + 用户维度返回历史会话。
 */
@Data
public class ListChatSessionsRequestDTO {

    /** 智能体 ID，必填 */
    private String agentId;

    /** 用户标识，必填 */
    private String userId;
}