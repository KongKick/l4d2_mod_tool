package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“创建智能体会话”接口的响应数据，对应 POST /api/v1/createSession 的 Response.data。
 * 使用方：trigger 层 AgentServiceController#createSession 组装返回。
 */

import lombok.Data;

/**
 * 创建智能体会话的响应，返回新建的会话 ID。
 * <p>
 * JSON 字段来源：由 IChatService#createSession 生成（后端会话工厂分配的会话标识），无对应持久化实体。
 */
@Data
public class CreateSessionResponseDTO {

    /** 新建会话 ID，必填；后续 chat / chatStream 请求需回传该值 */
    private String sessionId;
}
