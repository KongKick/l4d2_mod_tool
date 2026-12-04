package net.kick.bis.domain.agent.service.armory;

/*
 * 文件职责：智能体装配服务实现——遍历配置表，逐个交给策略链完成装配与注册。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false，启动监听器不创建时不会被调用）。
 * 关键依赖：DefaultArmoryFactory（提供链入口）、wrench 的 StrategyHandler（策略树框架）。
 * 被谁调用：app 模块 AiAgentAutoConfig.onApplicationEvent。
 * 数据来源/去向：配置表 → 策略链 → 注册到 Spring 容器（agentId 为 bean 名）。
 * 结构说明：Spring @Service，本身无状态。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.IArmoryService;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 智能体装配服务：遍历配置表，逐个通过策略链完成智能体装配与注册
 *
 * <p>职责边界：只做循环编排，不关心链内节点细节。
 * <p>生命周期：Spring 单例（@Service），字段注入 DefaultArmoryFactory。
 * <p>线程安全：无状态；但若并发调用，会并发向容器注册同名 Bean，需调用方保证串行（实际仅在启动时调用一次）。
 * <p>可变状态：无。
 */
@Slf4j
@Service
public class ArmoryService implements IArmoryService {

    @Autowired
    private DefaultArmoryFactory defaultArmoryFactory;

    /**
     * 逐个装配配置表中的智能体。
     *
     * @param aiAgentConfigTableVOS 待装配配置表
     * @throws Exception 链内任一节点抛出的异常（由 ExceptionNodeHandler/各节点直接抛出）
     * 副作用：每个配置都会创建 ADK Agent/InMemoryRunner，并以 agentId 动态注册 Bean。
     */
    @Override
    public void acceptArmoryAgents(List<AiAgentConfigTableVO> aiAgentConfigTableVOS) throws Exception {
        StrategyHandler<ArmoryCommandEntity, DefaultArmoryFactory.DynamicContext, AiAgentRegisterVO> strategyHandler = defaultArmoryFactory.armoryStrategyHandler();
        for (AiAgentConfigTableVO aiAgentConfigTableVO : aiAgentConfigTableVOS) {
            strategyHandler.apply(ArmoryCommandEntity.builder().aiAgentConfigTableVO(aiAgentConfigTableVO).build(),new DefaultArmoryFactory.DynamicContext());
        }
    }
}
