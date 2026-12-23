package net.kick.bis.domain.agent.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * YAML 智能体自定义项更新命令。
 *
 * <p>由 HTTP 层从请求 DTO 转换而来，避免 domain 层直接依赖 api 模块。
 * 字符串字段为 null 表示不修改对应配置项。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAgentConfigCustomUpdate {

    /** 展示名称；null 表示不修改 */
    private String agentName;

    /** 模型接口 Base URL；null 表示不修改 */
    private String baseUrl;

    /** 新的 API Key；null 或空白表示不修改密钥 */
    private String apiKey;

    /** true 表示清除已保存的 API Key */
    private Boolean clearApiKey;

    /** Completions 路径；null 表示不修改 */
    private String completionsPath;

    /** Embeddings 路径；null 表示不修改 */
    private String embeddingsPath;

    /** 模型名称；null 表示不修改 */
    private String model;

    /** 引用的模型配置主表 ID；非 null 表示切换到模型配置库 */
    private Long modelProviderId;

    /** true 表示解除模型配置库绑定，切换回手动填写模式 */
    private Boolean clearModelProvider;

    /** 完整 MCP 列表；null 表示不修改 */
    private List<AiAgentConfigTableVO.Module.ChatModel.ToolMcp> toolMcpList;

    /** 完整技能列表；null 表示不修改 */
    private List<AiAgentConfigTableVO.Module.ChatModel.Skill> skillList;

    /** 乐观并发版本号 */
    private Integer expectedRevision;
}