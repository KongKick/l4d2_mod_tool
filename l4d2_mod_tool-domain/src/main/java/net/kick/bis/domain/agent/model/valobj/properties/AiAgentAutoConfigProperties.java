package net.kick.bis.domain.agent.model.valobj.properties;

/*
 * 文件职责：绑定 ai.agent.config 前缀下的智能体配置（含总开关与多张配置表）。
 * 所属领域：agent（AI 装配骨架）。
 * 关键依赖：Spring Boot @ConfigurationProperties、AiAgentConfigTableVO。
 * 被谁调用：app 模块 AiAgentAutoConfig（@EnableConfigurationProperties + @ConditionalOnProperty）与 ChatService。
 * 数据来源/去向：仅来自配置文件（如 agent/test-agent.yml），不落盘。
 * 结构说明：默认 enabled=false —— 整个 AI 装配链默认不启动，仅保留骨架代码。
 */

import lombok.Data;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * AI Agent 自动装配配置：按 ai.agent.config 前缀绑定多个智能体配置表
 *
 * <p>职责边界：只承载配置；是否真正装配由 app 模块的 AiAgentAutoConfig 决定。
 * <p>生命周期：Spring 单例（@ConfigurationProperties Bean）。
 * <p>线程安全：配置绑定完成后只读使用；绑定期间由 Spring 单线程完成。
 * <p>可变状态：字段可写；enabled 默认 false，故 AI 装配链默认不启用。
 */
@Data
@ConfigurationProperties(prefix = "ai.agent.config", ignoreInvalidFields = true)
public class AiAgentAutoConfigProperties {

    /**
     * 是否启用AI Agent自动装配
     */
    private boolean enabled = false;

    private Map<String, AiAgentConfigTableVO> tables;

}
