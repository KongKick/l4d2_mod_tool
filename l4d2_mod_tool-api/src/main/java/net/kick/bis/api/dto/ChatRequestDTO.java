package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“智能体对话”接口的请求体，同时用于同步对话 POST /api/v1/chat 与流式对话 POST /api/v1/chatStream。
 * 使用方：trigger 层 AgentServiceController#chat / #chatStream，校验后转交 domain 的 IChatService#handleMessage / #handleMessageStream。
 */

import lombok.Data;

/**
 * 智能体对话请求，携带智能体、用户、会话标识与消息内容。
 * <p>
 * JSON 字段来源：前端聊天输入；agentId、userId、message 必填（Controller 用 StringUtils.isBlank 校验），
 * sessionId 可空——为空时 Controller 先调用 createSession 自动建会话。
 */
@Data
public class ChatRequestDTO {

    /** 智能体 ID，必填；对应 AiAgentConfigResponseDTO#agentId */
    private String agentId;
    /** 用户 ID，必填；与创建会话时使用的 userId 一致，否则会话归属不匹配 */
    private String userId;
    /** 会话 ID，可空；/chat 为空时自动创建新会话；/chatStream 为空时回退到该 userId 最近一次会话，仍无则抛参数异常 */
    private String sessionId;
    /** 用户消息正文，必填；流式接口中原样写入日志与下游智能体 */
    private String message;

}
