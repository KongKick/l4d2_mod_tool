package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载同步对话 POST /api/v1/chat 的响应数据。
 * 使用方：trigger 层 AgentServiceController#chat 把 IChatService#handleMessage 返回的多条消息拼接后组装。
 */

import lombok.Data;

/**
 * 智能体对话响应，返回模型生成的回复内容。
 * <p>
 * JSON 字段来源：IChatService#handleMessage 返回的 List&lt;String&gt; 以换行符（Constants.NEWLINE）拼接而成，
 * 无持久化实体对应；流式接口 chatStream 不使用本 DTO。
 */
@Data
public class ChatResponseDTO {

    /** 模型回复全文，多段消息以 "\n" 拼接；可能为空串（消息列表为空时返回 Response.empty） */
    private String content;
}
