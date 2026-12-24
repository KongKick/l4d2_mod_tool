package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“会话列表”接口中的单条会话摘要，对应 POST /api/v1/listChatSessions 的 Response.data 元素。
 * 使用方：trigger 层 AgentServiceDtoConverter#toChatSessionSummaryDTO 组装；前端会话历史列表消费。
 */

import lombok.Data;

/**
 * 会话摘要（历史会话列表项）。
 */
@Data
public class ChatSessionSummaryDTO {

    /** 会话 ID */
    private String sessionId;

    /** 会话标题（首条用户消息自动生成，可手动重命名） */
    private String title;

    /** 已持久化事件数 */
    private Integer eventCount;

    /** 最后消息时间，epoch 毫秒（列表按它倒序） */
    private Long lastMessageAt;

    /** 会话创建时间，epoch 毫秒 */
    private Long createdAt;
}