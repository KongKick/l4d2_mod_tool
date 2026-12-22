package net.kick.bis.api.dto;

import lombok.Data;

/**
 * 智能体配置编辑详情（GET/PUT /api/v1/aiAgent/configs/{agentId} 返回值）。
 *
 * <p>config 内的 apiKey 恒为 null，只通过 apiKeySet 告知是否已配置密钥。
 */
@Data
public class AiAgentConfigDetailDTO {

    /** 智能体 ID */
    private String agentId;

    /** 智能体展示名称 */
    private String agentName;

    /** 智能体描述 */
    private String agentDesc;

    /** 是否启用 */
    private Boolean enabled;

    /** 配置来源：YAML（只读，仅可切换启用状态）/ CUSTOM（前端自定义，可编辑） */
    private String source;

    /** 已保存配置的版本号（保存时作为 expectedRevision 传回） */
    private Integer revision;

    /** 运行态：READY / FAILED / DISABLED / NOT_LOADED */
    private String status;

    /** 装配失败原因 */
    private String error;

    /** 是否已保存 API Key（不返回密钥明文） */
    private Boolean apiKeySet;

    /** 提示词是否隐藏（YAML 智能体或继承自 YAML 提示词的智能体：详情中的 instruction 为脱敏占位） */
    private Boolean promptHidden;

    /** 脱敏后的完整配置：module.aiApi.apiKey 恒为 null */
    private AiAgentConfigDTO config;
}