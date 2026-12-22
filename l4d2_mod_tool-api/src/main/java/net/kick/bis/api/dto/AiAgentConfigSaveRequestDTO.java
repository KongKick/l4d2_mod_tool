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

    /**
     * 新建配置时继承提示词的来源智能体 ID（仅来源提示词被隐藏、前端拿不到明文时需要）。
     * 服务端按子智能体名称/顺序把来源配置里的真实提示词写入占位提示词字段，不向前端暴露明文。
     */
    private String inheritFromAgentId;
}