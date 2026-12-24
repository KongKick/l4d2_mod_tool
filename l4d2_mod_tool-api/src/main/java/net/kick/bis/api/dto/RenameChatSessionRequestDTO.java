package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“重命名会话”接口（POST /api/v1/renameChatSession）的请求体。
 * 使用方：trigger 层 AgentServiceController#renameChatSession。
 */

import lombok.Data;

/**
 * 重命名会话请求。
 */
@Data
public class RenameChatSessionRequestDTO {

    /** 会话 ID，必填 */
    private String sessionId;

    /** 新标题，必填（去首尾空白后最多 100 字） */
    private String title;
}