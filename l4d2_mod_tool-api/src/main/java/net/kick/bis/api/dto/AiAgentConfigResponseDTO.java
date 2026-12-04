package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“智能体配置列表”接口的响应元素，对应 GET /api/v1/queryAiAgentConfigList 的 Response.data 列表项。
 * 使用方：trigger 层 AgentServiceController#queryAiAgentConfigList，由 domain 的 AiAgentConfigTableVO.Agent 映射而来。
 */

import lombok.Data;

/**
 * 智能体配置响应对象
 *
 * 2026/1/20 08:18
 */

@Data
public class AiAgentConfigResponseDTO {
    /**
     * 智能体ID
     */
    private String agentId;

    /**
     * 智能体名称
     */
    private String agentName;

    /**
     * 智能体描述
     */
    private String agentDesc;

}
