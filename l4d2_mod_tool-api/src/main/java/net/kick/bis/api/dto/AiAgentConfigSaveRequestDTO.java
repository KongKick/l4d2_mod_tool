package net.kick.bis.api.dto;

import lombok.Data;

/**
 * 保存智能体配置请求（PUT /api/v1/aiAgent/configs/{agentId}）。
 */
@Data
public class AiAgentConfigSaveRequestDTO {

    /** 完整配置（module.aiApi.apiKey 可留空，由 apiKey / clearApiKey 决定） */
    private AiAgentConfigDTO config;

    /** 新 API Key：null 或空白表示沿用已保存的密钥 */
    private String apiKey;

    /** 是否清除已保存的 API Key；与 apiKey 同时提供清除优先 */
    private Boolean clearApiKey;

    /** 打开编辑页时读取到的版本号；用于并发保护，新建时传 null 或 0 */
    private Integer expectedRevision;
}