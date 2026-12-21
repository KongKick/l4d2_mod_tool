package net.kick.bis.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 智能体配置导入解析结果。
 *
 * <p>识别出的格式为 json / yaml 时：
 * config 为完整配置（与导出 JSON 同构，config.module.aiApi.apiKey 恒为 null），
 * apiKey 单独返回导入文件中的真实密钥，供前端表单回填和后续保存使用。
 *
 * <p>识别出的格式为 draw 时：
 * config 为空，agents / agentWorkflows / runner / entry 组成拓扑片段，用于合并到当前可编辑配置。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAgentConfigImportDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 实际识别出的格式：json / yaml / draw */
    private String format;

    /** 完整智能体配置；draw 格式时为空 */
    private AiAgentConfigDTO config;

    /** 导入内容中的 API Key；未配置时为空。前端只用于表单回填，不写日志 */
    private String apiKey;

    /** draw 拓扑入口名称 */
    private String entry;

    /** draw 拓扑中的子智能体定义 */
    private List<AiAgentConfigDTO.Module.Agent> agents;

    /** draw 拓扑中的工作流定义 */
    private List<AiAgentConfigDTO.Module.AgentWorkflow> agentWorkflows;

    /** draw 拓扑中的运行器配置 */
    private AiAgentConfigDTO.Module.Runner runner;
}