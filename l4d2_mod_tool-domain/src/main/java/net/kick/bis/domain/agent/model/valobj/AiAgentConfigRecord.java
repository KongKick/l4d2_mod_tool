package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：智能体配置持久化记录——持久化配置对象 + 乐观并发版本号。
 * 所属领域：agent。
 * 关键依赖：AiAgentConfigTableVO（装配输入模型）。
 * 被谁调用：AiAgentConfigRepository（infrastructure 实现）与 AiAgentConfigService（domain 服务）。
 * 数据来源/去向：ai_agent_config 表 ↔ 本对象；config 中的 apiKey 仅在仓储内部与独立列互转。
 * 结构说明：不直接暴露给 HTTP 接口；对外使用 api 模块的 DTO 并剔除密钥。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 智能体配置持久化记录。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAgentConfigRecord {

    /** 完整配置（包含 apiKey，供装配链使用；对外输出前必须清空 apiKey） */
    private AiAgentConfigTableVO config;

    /** 配置版本号：每次成功保存 +1，用于前端会话失效判断与并发保护 */
    private Integer revision;

    /** 展示名称是否被用户在界面上改过：YAML 重新同步时保留该名称 */
    private Boolean nameOverridden;

    /** 启用状态是否被用户在界面上切换过：YAML 重新同步时保留该状态 */
    private Boolean enabledOverridden;

    /** MCP 列表（toolMcpList）是否被用户自定义过：YAML 重新同步时保留该列表 */
    private Boolean mcpOverridden;

    /** 技能列表（skillList）是否被用户自定义过：YAML 重新同步时保留该列表 */
    private Boolean skillOverridden;

    /** 模型接入（Base URL / API Key / 路径 / 模型名称）是否被用户自定义过：YAML 重新同步时整体保留 */
    private Boolean modelOverridden;

    /** 工作流编排（子智能体 / 工作流 / 入口）是否被自定义过：YAML 重新同步时整体保留（含 AI 工具写入） */
    private Boolean workflowOverridden;

    /** 提示词是否隐藏：继承自 YAML 提示词的自定义配置保存后仍不向页面展示 instruction 明文 */
    private Boolean promptHidden;
}