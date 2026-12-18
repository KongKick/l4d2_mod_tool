package net.kick.bis.config;

/*
 * 层次：应用启动层（l4d2_mod_tool-app）—— 配置类。
 * 职责：在应用启动完成后，按 ai.agent.config.tables 配置批量注册/装配智能体。
 * 使用方：Spring Boot 容器（ApplicationReadyEvent 监听）；被装配对象为 domain 的 IArmoryService。
 * 生效条件：仅当配置 ai.agent.config.enabled=true 时才创建本 Bean。
 */

import com.alibaba.fastjson2.JSON;
import com.google.adk.utils.CollectionUtils;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.properties.AiAgentAutoConfigProperties;
import net.kick.bis.domain.agent.service.IArmoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 智能体自动装配配置，应用启动完成后按配置表批量注册智能体。
 * <p>
 * 生效条件：@ConditionalOnProperty(prefix="ai.agent.config", name="enabled", havingValue="true")，
 * 即 yml 中 ai.agent.config.enabled=true 才创建本监听器；未配置或为 false 时整个自动装配链都不会初始化。
 * 默认行为：不配置即等同于关闭，启动后不装配任何智能体。
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(AiAgentAutoConfigProperties.class)
// 未启用 AI Agent 时不创建该监听器，避免启动期连带初始化整条 AI 装配链
@ConditionalOnProperty(prefix = "ai.agent.config", name = "enabled", havingValue = "true")
public class AiAgentAutoConfig implements ApplicationListener<ApplicationReadyEvent> {

    /** ai.agent.config 下的配置表（tables：智能体 ID → 定义），由 @EnableConfigurationProperties 绑定 */
    @Autowired
    private AiAgentAutoConfigProperties aiAgentAutoConfigProperties;

    /** 智能体装配服务（domain 层），负责把配置表转换为可运行的智能体 */
    @Autowired
    private IArmoryService armoryService;

    /**
     * 应用就绪后执行智能体装配。
     * <p>
     * 这里再次判断 isEnabled() 与 @ConditionalOnProperty 重复（Bean 已按该属性创建），属于冗余保护；
     * 装配异常会被包装为 RuntimeException 抛出，导致启动失败。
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
            Collection<AiAgentConfigTableVO> values = aiAgentAutoConfigProperties.getTables().values();
            if (CollectionUtils.isNullOrEmpty(values)){
                log.info("Ai Agent 暂无智能体可装配");
            }
            List<AiAgentConfigTableVO> list = values.stream().filter(Objects::nonNull)
                    .filter(AiAgentConfigTableVO::getIsEnabled)
                    .toList();
            log.info("Ai Agent 智能体装配 {}", JSON.toJSONString(list));
            armoryService.acceptArmoryAgents(list);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

}
