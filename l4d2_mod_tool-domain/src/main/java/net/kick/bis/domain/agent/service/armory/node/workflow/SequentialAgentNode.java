package net.kick.bis.domain.agent.service.armory.node.workflow;

/*
 * 文件职责：顺序工作流节点——把配置的子智能体组装为 ADK SequentialAgent。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK SequentialAgent、AgentWorkflowNode（回弹继续消费）。
 * 被谁调用：AgentWorkflowNode.get 在类型为 Sequential 时返回本节点。
 * 数据来源/去向：DynamicContext.agentWorkflows 队列 → agentGroup/lastAgent。
 * 结构说明：与 Parallel/Loop 节点结构几乎一致，仅构建的 Agent 类型不同。
 */

import com.google.adk.agents.SequentialAgent;
import com.google.adk.utils.CollectionUtils;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.armory.AbstractArmorySupport;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.domain.agent.service.armory.node.AgentWorkflowNode;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Objects;
import java.util.Queue;

/**
 * 顺序工作流节点：把配置的子智能体组装为 SequentialAgent 顺序执行
 *
 * <p>职责边界：只构建 SequentialAgent。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无状态。
 * <p>可变状态：无。
 */
@Service
public class SequentialAgentNode extends AbstractArmorySupport {

    /**
     * 处理完一个工作流后回弹到 AgentWorkflowNode 继续装配下一个。
     * @Lazy 打破 AgentWorkflowNode 与 WorkflowNode 的循环依赖(Boot 3 默认禁止循环引用)
     */
    @Lazy
    @Autowired
    private AgentWorkflowNode agentWorkflowNode;

    /**
     * 消费队首配置并构建 SequentialAgent；队列空则直接路由。
     *
     * @param requestParameter 装配命令
     * @param dynamicContext 装配上下文（读队列，写 agentGroup/lastAgent）
     * @return 下一跳执行结果
     * @throws RuntimeException 队首为空时
     * 副作用：无外部 IO。
     */
    @Override
    protected AiAgentRegisterVO doApply(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        log.info("Ai Agent 装配操作 - SequentialAgentNode");
        Queue<DefaultArmoryFactory.DynamicContext.AgentWorkflow> agentWorkflows = dynamicContext.getAgentWorkflows();
        if (CollectionUtils.isNullOrEmpty(agentWorkflows)) return router(requestParameter,dynamicContext);
        DefaultArmoryFactory.DynamicContext.AgentWorkflow agentWorkflow = agentWorkflows.poll();
        if (Objects.isNull(agentWorkflow)) throw new RuntimeException("SequentialAgentNode - 当前 agentWorkflow 为空");
        SequentialAgent sequentialAgent = SequentialAgent.builder()
                .name(agentWorkflow.getName())
                .description(agentWorkflow.getDescription())
                .subAgents(new ArrayList<>(agentWorkflow.getSubAgents()))
                .build();

        dynamicContext.getAgentGroup().put(sequentialAgent.name(),sequentialAgent);
        dynamicContext.setLastAgent(sequentialAgent);
        return router(requestParameter,dynamicContext);
    }

    /**
     * @param requestParameter 装配命令（未使用）
     * @param dynamicContext 装配上下文（未使用）
     * @return 回弹节点 AgentWorkflowNode
     */
    @Override
    public StrategyHandler<ArmoryCommandEntity, DefaultArmoryFactory.DynamicContext, AiAgentRegisterVO> get(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        // 处理完当前工作流后统一回弹 AgentWorkflowNode:
        // 由它按游标消费配置中的下一个工作流,全部消费完再路由到 RunnerNode
        return agentWorkflowNode;
    }
}
