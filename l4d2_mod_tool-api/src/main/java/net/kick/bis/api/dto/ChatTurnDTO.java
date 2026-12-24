package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“会话轮次列表”接口中的单轮对话投影，对应 POST /api/v1/listSessionTurns 的 Response.data 元素。
 * 使用方：trigger 层 AgentServiceDtoConverter#toChatTurnDTO 组装；前端切换历史会话时回填消息气泡。
 */

import lombok.Data;

/**
 * 单轮对话投影（用户提问 + 助手回答）。
 */
@Data
public class ChatTurnDTO {

    /** 轮次 ID */
    private String turnId;

    /** 用户输入文本 */
    private String userText;

    /** 助手正式回答全文 */
    private String assistantText;

    /** 助手思考过程全文 */
    private String thinkingText;

    /** 轮次状态：streaming / completed / failed / cancelled */
    private String status;

    /** 失败原因（status=failed 时有值） */
    private String errorMessage;

    /** 输入 token 数 */
    private Integer promptTokens;

    /** 输出 token 数 */
    private Integer completionTokens;

    /** 轮次创建时间，epoch 毫秒 */
    private Long createdAt;

    /** 轮次结束时间，epoch 毫秒 */
    private Long finishTime;
}