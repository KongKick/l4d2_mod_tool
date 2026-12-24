package net.kick.bis.domain.agent.service.armory;

/*
 * 文件职责：智能体装配服务实现——把单个配置交给策略链装配并返回运行器包装对象。
 * 所属领域：agent。
 * 关键依赖：DefaultArmoryFactory（提供链入口）。
 * 被谁调用：AiAgentConfigService / 启动引导。
 * 数据来源/去向：配置表 → 策略链 → AiAgentRegisterVO；不再直接写 Spring 容器。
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

import java.util.ArrayList;
import java.util.List;

/**
 * 智能体装配服务：把配置转换为可运行的 Runner。
 *
 * <p>职责边界：只负责调用策略链完成一次装配；结果登记、替换、会话归属由调用方与运行态注册表负责。
 * <p>生命周期：Spring 单例（@Service），字段注入 DefaultArmoryFactory。
 * <p>线程安全：无状态，可被串行调用；并发装配由上层 AiAgentConfigService 按 agentId 加锁。
 */
@Slf4j
@Service
public class ArmoryService implements IArmoryService {

    @Autowired
    private DefaultArmoryFactory defaultArmoryFactory;

    /**
     * 装配单个智能体配置。
     *
     * @param aiAgentConfigTableVO 智能体配置
     * @return 装配好的运行器包装对象
     * @throws Exception 链内任一节点抛出的异常
     * 副作用：创建 ADK Agent/Runner（注入 SqliteSessionService）；本地 MCP/技能初始化可能读取容器或磁盘资源。
     */
    @Override
    public AiAgentRegisterVO assembleAgent(AiAgentConfigTableVO aiAgentConfigTableVO) throws Exception {
        if (aiAgentConfigTableVO == null) {
            throw new IllegalArgumentException("智能体配置不能为空");
        }
        StrategyHandler<ArmoryCommandEntity, DefaultArmoryFactory.DynamicContext, AiAgentRegisterVO> strategyHandler =
                defaultArmoryFactory.armoryStrategyHandler();
        return strategyHandler.apply(
                ArmoryCommandEntity.builder().aiAgentConfigTableVO(aiAgentConfigTableVO).build(),
                new DefaultArmoryFactory.DynamicContext());
    }

    /**
     * 批量装配（保留兼容入口，装配结果按输入顺序返回）。
     *
     * @param aiAgentConfigTableVOS 待装配的配置表列表
     * @return 装配结果列表
     * @throws Exception 任一配置装配失败时抛出
     * 副作用：创建 ADK Agent/Runner，不写 Spring 容器。
     */
    @Override
    public List<AiAgentRegisterVO> acceptArmoryAgents(List<AiAgentConfigTableVO> aiAgentConfigTableVOS) throws Exception {
        List<AiAgentRegisterVO> result = new ArrayList<>();
        if (aiAgentConfigTableVOS == null) {
            return result;
        }
        for (AiAgentConfigTableVO config : aiAgentConfigTableVOS) {
            result.add(assembleAgent(config));
        }
        return result;
    }
}