package net.kick.bis.domain.agent.service;

/*
 * 文件职责：智能体配置管理端口——配置列表/详情、保存并热更新、重新应用、YAML 种子导入与启动装配。
 * 所属领域：agent。
 * 关键依赖：AiAgentConfigTableVO、AiAgentConfigRecord、AiAgentRuntime。
 * 被谁调用：trigger 层的 AiAgentConfigController 与 app 层的启动引导 AiAgentAutoConfig。
 * 数据来源/去向：ai_agent_config 表 ↔ 本服务 ↔ ArmoryService / AgentRuntimeRegistry。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentConfigCustomUpdate;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowApplyResult;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowPlan;

import java.util.List;
import java.util.Map;

/**
 * 智能体配置管理接口。
 */
public interface IAiAgentConfigService {

    /**
     * 启动引导：配置表为空时导入 YAML 种子，然后逐个应用数据库中的配置。
     * 单个配置失败只记录运行态错误，不阻断应用启动。
     *
     * @param seedTables YAML 中的配置表（key 为配置名），可为 null/空
     */
    void bootstrap(Map<String, AiAgentConfigTableVO> seedTables);

    /**
     * 查询全部已保存配置（按 agentId 排序）。
     *
     * @return 配置记录列表
     */
    List<AiAgentConfigRecord> listConfigs();

    /**
     * 查询指定智能体配置。
     *
     * @param agentId 智能体 ID
     * @return 配置记录；不存在返回 null
     */
    AiAgentConfigRecord getConfig(String agentId);

    /**
     * 查询指定智能体的当前运行态。
     *
     * @param agentId 智能体 ID
     * @return 运行态；未加载返回 null
     */
    AiAgentRuntime getRuntime(String agentId);

    /**
     * 判断指定智能体是否由 YAML 文件配置（基础结构只读，允许自定义展示名称、启用状态、模型接入、MCP 与技能）。
     *
     * @param agentId 智能体 ID
     * @return true 表示来自 YAML 配置
     */
    boolean isYamlConfigured(String agentId);

    /**
     * 保存并应用配置：校验 → 装配候选运行实例 → 写入数据库 → 原子替换运行态。
     * 装配或校验失败时不修改数据库与旧运行实例。
     *
     * @param agentId          路径中的智能体 ID
     * @param submittedConfig  提交的配置（不含密钥时 apiKey 可为空）
     * @param newApiKey        新 API Key；null 或空白表示沿用旧密钥
     * @param clearApiKey      true 表示显式清空密钥（仅对已有配置有意义）
     * @param expectedRevision 前端读取到的版本号，非空时必须与当前版本一致
     * @return 保存后的配置记录（含实际使用的 apiKey，由接口层脱敏后再返回）
     * @throws IllegalArgumentException 校验/装配/版本冲突失败
     */
    AiAgentConfigRecord saveAndApply(String agentId, AiAgentConfigTableVO submittedConfig,
                                     String newApiKey, Boolean clearApiKey, Integer expectedRevision);

    /**
     * 保存并应用配置（支持新建时从已有智能体继承隐藏提示词）。
     *
     * @param inheritFromAgentId 仅新建时生效：来源智能体 ID，把来源真实提示词填入带脱敏占位的子智能体，
     *                           并在来源提示词隐藏时让新配置继续保持提示词脱敏；可为 null
     * @return 保存后的配置记录（含实际使用的 apiKey，由接口层脱敏后再返回）
     */
    AiAgentConfigRecord saveAndApply(String agentId, AiAgentConfigTableVO submittedConfig,
                                     String newApiKey, Boolean clearApiKey, Integer expectedRevision,
                                     String inheritFromAgentId);

    /**
     * 重新应用数据库中已保存的配置。
     *
     * @param agentId 智能体 ID
     * @return 重新装配后的配置记录
     * @throws IllegalArgumentException 配置不存在、校验失败或装配失败
     */
    AiAgentConfigRecord applySaved(String agentId);

    /**
     * 模型配置库变更后，重新应用所有引用该主表且处于启用状态的智能体。
     *
     * <p>逐个应用，单个失败不回滚已保存的模型配置，也不向调用方抛出；失败说明随返回值交给界面提示。
     *
     * @param modelProviderId 模型配置主表 ID
     * @return 失败说明列表（格式：agentId 名称：错误原因）；全部成功或没有引用时为空列表
     */
    List<String> reapplyByModelProvider(Long modelProviderId);

    /**
     * 切换已保存配置的启用状态（YAML 配置与自定义配置均可用）。只改启用标记，不修改其他配置内容。
     * 启用时校验并装配，成功后才落库并替换运行态；禁用时落库并移除运行态。
     *
     * @param agentId          智能体 ID
     * @param enabled          目标启用状态
     * @param expectedRevision 前端读取到的版本号，非空时必须与当前版本一致
     * @return 更新后的配置记录
     * @throws IllegalArgumentException 配置不存在、版本冲突、校验失败或装配失败
     */
    AiAgentConfigRecord setEnabled(String agentId, Boolean enabled, Integer expectedRevision);

    /**
     * 仅修改智能体展示名称（YAML 配置与自定义配置均可用，agentId 与其余配置不变）。
     * 只需校验名称非空并落库；运行实例为 READY 时同步替换登记对象中的名称，不重新装配、不重置会话。
     *
     * @param agentId          智能体 ID（不可修改）
     * @param agentName        新的展示名称
     * @param expectedRevision 前端读取到的版本号，非空时必须与当前版本一致
     * @return 更新后的配置记录
     * @throws IllegalArgumentException 配置不存在、名称为空或版本冲突
     */
    AiAgentConfigRecord rename(String agentId, String agentName, Integer expectedRevision);

    /**
     * 自定义 YAML 配置智能体的展示名称、模型接入、MCP 与技能。
     * 仅修改命令中非 null 的字段（模型接入包括 Base URL / API Key / 路径 / 模型名称），
     * 其他 YAML 基础结构保持不变；对应覆盖标记会记录，后续 YAML 同步时不会覆盖用户自定义内容。
     *
     * @param agentId 智能体 ID
     * @param update  自定义项更新命令
     * @return 更新后的配置记录
     */
    AiAgentConfigRecord updateCustomConfig(String agentId, AiAgentConfigCustomUpdate update);

    /**
     * 仅替换智能体自身的工作流编排：子智能体（agents）、工作流（agentWorkflows）与入口（runner.agentName），
     * 不修改模型接入、MCP、技能与展示信息。校验 → 装配 → 落库 → 原子替换运行态；
     * 校验或装配失败时数据库与旧运行实例保持不变。
     *
     * <p>YAML 来源的智能体也允许通过本方法保存编排，成功后记录 workflowOverridden 标记，
     * 后续 YAML 同步会保留 AI 写入的工作流，不会因重启被 YAML 文件覆盖。
     * 新运行实例在下一轮对话生效，当前正在执行的事件流继续使用旧 Runner。
     *
     * @param agentId 智能体 ID（通常来自当前工具调用上下文）
     * @param plan    完整编排方案；dryRun=true 时只校验与装配预览，不落库也不替换运行态
     * @return 编排结果说明
     * @throws IllegalArgumentException 配置不存在、版本冲突、方案非法、校验或装配失败
     */
    AiAgentWorkflowApplyResult applyWorkflowPlan(String agentId, AiAgentWorkflowPlan plan);

    /**
     * 删除自定义智能体配置（仅 CUSTOM 可删除；YAML 配置由文件维护，删除会被拒绝）。
     * 逻辑删除数据库记录并立即从运行态注册表移除实例、释放会话；失败时不产生任何副作用。
     *
     * @param agentId          智能体 ID
     * @param expectedRevision 前端读取到的版本号，非空时必须与当前版本一致
     * @return true 表示删除成功
     * @throws IllegalArgumentException 配置不存在、来自 YAML 或版本冲突
     */
    boolean deleteCustom(String agentId, Integer expectedRevision);
}