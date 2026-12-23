package net.kick.bis.api.dto;

import lombok.Data;

import java.util.List;

/**
 * 保存 YAML 智能体自定义项请求（PUT /api/v1/aiAgent/configs/{agentId}/custom）。
 *
 * <p>YAML 配置的提示词、appName、子智能体、工作流与 Runner 保持只读；
 * 允许用户自定义展示名称、模型接入（Base URL / API Key / 路径 / 模型名称）、
 * MCP 列表（本地 + 远程）与技能列表。字段为 null 表示不修改该项。
 */
@Data
public class AiAgentConfigCustomRequestDTO {

    /** 展示名称；为 null 时保持不变 */
    private String agentName;

    /** 模型接口 Base URL；为 null 时保持不变 */
    private String baseUrl;

    /** 新的 API Key；为空或 null 表示沿用已保存密钥（由 clearApiKey 决定是否清除） */
    private String apiKey;

    /** true 表示清除已保存的 API Key */
    private Boolean clearApiKey;

    /** Completions 路径；为 null 时保持不变 */
    private String completionsPath;

    /** Embeddings 路径；为 null 时保持不变 */
    private String embeddingsPath;

    /** 模型名称；为 null 时保持不变 */
    private String model;

    /** 引用的模型配置主表 ID；非 null 时切换到模型配置库的指定主表 */
    private Long modelProviderId;

    /** true 表示解除模型配置库引用，切换回手动填写模式 */
    private Boolean clearModelProvider;

    /** 完整 MCP 列表（包含 local / sse / streamableHttp / stdio）；非 null 时参与对比和保存 */
    private List<AiAgentConfigDTO.Module.ChatModel.ToolMcp> toolMcpList;

    /** 技能目录列表；非 null 时参与对比和保存 */
    private List<AiAgentConfigDTO.Module.ChatModel.Skill> skillList;

    /** 前端读取到的配置版本号，用于并发保护 */
    private Integer expectedRevision;
}