package net.kick.bis.api.dto;

import lombok.Data;

/**
 * 智能体配置摘要（GET /api/v1/aiAgent/configs 列表项）。
 */
@Data
public class AiAgentConfigSummaryDTO {

    /** 智能体 ID */
    private String agentId;

    /** 智能体展示名称 */
    private String agentName;

    /** 智能体描述 */
    private String agentDesc;

    /** 是否启用 */
    private Boolean enabled;

    /** 配置来源：YAML（只读）/ CUSTOM（可编辑） */
    private String source;

    /** 提示词是否隐藏（YAML 智能体或继承自隐藏提示词的智能体） */
    private Boolean promptHidden;

    /** 模型名称 */
    private String model;

    /** 已保存配置的版本号 */
    private Integer revision;

    /** 运行态：READY / FAILED / DISABLED / NOT_LOADED */
    private String status;

    /** 装配失败原因（FAILED 时有值） */
    private String error;
}