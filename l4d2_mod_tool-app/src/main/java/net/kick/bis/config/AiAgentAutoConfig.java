package net.kick.bis.config;

/*
 * 层次：应用启动层（l4d2_mod_tool-app）—— 配置类。
 * 职责：应用启动完成后，把 YAML 配置作为首次启动种子交给智能体配置服务，并装配数据库中的配置。
 * 使用方：Spring Boot 容器（ApplicationReadyEvent 监听）。
 * 生效条件：仅当配置 ai.agent.config.enabled=true 时才创建本 Bean。
 * 数据来源：YAML 仅作为空库时的初始种子；后续以 SQLite 的 ai_agent_config 表为唯一真源。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.properties.AiAgentAutoConfigProperties;
import net.kick.bis.domain.agent.service.IAiAgentConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/**
 * 智能体启动引导配置。
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(AiAgentAutoConfigProperties.class)
@ConditionalOnProperty(prefix = "ai.agent.config", name = "enabled", havingValue = "true")
public class AiAgentAutoConfig implements ApplicationListener<ApplicationReadyEvent> {

    @Autowired
    private AiAgentAutoConfigProperties aiAgentAutoConfigProperties;

    @Autowired
    private IAiAgentConfigService aiAgentConfigService;

    /**
     * 应用就绪后执行：空库导入 YAML 种子，然后逐个装配数据库配置。
     * 单个智能体配置错误只会把该智能体标记为 FAILED，不会导致整个应用启动失败。
     *
     * @param event 应用就绪事件
     */
    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (!aiAgentAutoConfigProperties.isEnabled()) {
            log.info("Ai Agent 自动装配未启用(ai.agent.config.enabled=false),跳过装配");
            return;
        }
        try {
            Map<String, AiAgentConfigTableVO> tables = aiAgentAutoConfigProperties.getTables();
            if (tables == null || tables.isEmpty()) {
                log.warn("AI Agent 已启用，但未读取到任何 YAML 智能体种子（请检查 classpath:agent/*.yaml 是否存在，native 镜像还需登记资源）");
            }
            aiAgentConfigService.bootstrap(tables);
        } catch (Exception e) {
            // bootstrap 内部已按智能体隔离异常，这里仅兜底极端情况，避免拖垮应用启动
            log.error("Ai Agent 启动装配出现未预期异常：{}", e.getMessage(), e);
        }
    }
}