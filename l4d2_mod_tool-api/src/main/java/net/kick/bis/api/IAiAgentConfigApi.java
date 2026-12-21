package net.kick.bis.api;

import net.kick.bis.api.dto.AiAgentConfigCustomRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigDetailDTO;
import net.kick.bis.api.dto.AiAgentConfigOptionsDTO;
import net.kick.bis.api.dto.AiAgentConfigRenameRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigSaveRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigSummaryDTO;
import net.kick.bis.api.dto.AiAgentConfigToggleRequestDTO;
import net.kick.bis.api.response.Response;

import java.util.List;

/**
 * 智能体配置管理 API 契约。
 */
public interface IAiAgentConfigApi {

    /**
     * 查询智能体配置摘要列表。
     *
     * @return 配置摘要列表
     */
    Response<List<AiAgentConfigSummaryDTO>> listConfigs();

    /**
     * 查询单个智能体配置详情（密钥脱敏）。
     *
     * @param agentId 智能体 ID
     * @return 配置详情
     */
    Response<AiAgentConfigDetailDTO> getConfig(String agentId);

    /**
     * 保存并应用智能体配置。
     *
     * @param agentId 智能体 ID
     * @param requestDTO 保存请求
     * @return 保存后的配置详情
     */
    Response<AiAgentConfigDetailDTO> saveConfig(String agentId, AiAgentConfigSaveRequestDTO requestDTO);

    /**
     * 重新应用已保存的配置。
     *
     * @param agentId 智能体 ID
     * @return 应用后的配置详情
     */
    Response<AiAgentConfigDetailDTO> applyConfig(String agentId);

    /**
     * 切换智能体启用状态（只改启用标记；YAML 配置也只能通过本接口启停）。
     *
     * @param agentId 智能体 ID
     * @param requestDTO 启用状态请求
     * @return 更新后的配置详情
     */
    Response<AiAgentConfigDetailDTO> setEnabled(String agentId, AiAgentConfigToggleRequestDTO requestDTO);

    /**
     * 仅修改智能体展示名称（YAML 配置也可用；agentId 与其余配置不可改）。
     *
     * @param agentId 智能体 ID（不可变更）
     * @param requestDTO 新名称请求
     * @return 更新后的配置详情
     */
    Response<AiAgentConfigDetailDTO> rename(String agentId, AiAgentConfigRenameRequestDTO requestDTO);

    /**
     * 自定义 YAML 配置智能体的展示名称、模型接入、MCP 列表与技能列表。
     *
     * @param agentId 智能体 ID
     * @param requestDTO 自定义项请求，null 字段表示不修改
     * @return 更新后的配置详情
     */
    Response<AiAgentConfigDetailDTO> saveCustomConfig(String agentId, AiAgentConfigCustomRequestDTO requestDTO);

    /**
     * 查询前端可选的本地 MCP 服务与插件列表。
     *
     * @return 候选项
     */
    Response<AiAgentConfigOptionsDTO> options();
}