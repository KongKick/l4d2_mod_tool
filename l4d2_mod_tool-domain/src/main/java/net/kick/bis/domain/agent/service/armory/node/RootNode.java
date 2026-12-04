package net.kick.bis.domain.agent.service.armory.node;

/*
 * 文件职责：装配链入口节点，本身不做装配，只把控制权交给 AiApiNode。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：AiApiNode（下一跳）。
 * 被谁调用：DefaultArmoryFactory.armoryStrategyHandler 返回本节点作为链头。
 * 数据来源/去向：透传 ArmoryCommandEntity 与 DynamicContext。
 * 结构说明：无状态 Spring 单例。
 */

import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.armory.AbstractArmorySupport;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 装配链入口节点：直接路由到 AI 接口节点
 *
 * <p>职责边界：仅作为链头占位，无业务逻辑。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无状态。
 * <p>可变状态：无。
 */
@Service
public class RootNode extends AbstractArmorySupport {

    @Autowired
    private AiApiNode aiApiNode;

    /**
     * @param requestParameter 装配命令
     * @param dynamicContext 装配上下文
     * @return 下一跳执行结果
     * @throws Exception 下游节点异常
     */
    @Override
    protected AiAgentRegisterVO doApply(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        return router(requestParameter,dynamicContext);
    }

    /**
     * @param requestParameter 装配命令（未使用）
     * @param dynamicContext 装配上下文（未使用）
     * @return 下一跳节点 AiApiNode
     */
    @Override
    public StrategyHandler<ArmoryCommandEntity, DefaultArmoryFactory.DynamicContext, AiAgentRegisterVO> get(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        return aiApiNode;
    }
}
