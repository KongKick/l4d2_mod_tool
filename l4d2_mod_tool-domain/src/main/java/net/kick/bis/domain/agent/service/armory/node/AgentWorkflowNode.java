package net.kick.bis.domain.agent.service.armory.node;

/*
 * 文件职责：工作流节点——把配置中的工作流转换为 ADK 组合 Agent 并登记，再按类型路由到具体工作流节点。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK 的 BaseAgent/组合 Agent、AgentTypeEnum、三个 workflow 节点与 RunnerNode。
 * 被谁调用：AgentNode.get 指定为下一跳；workflow 节点处理完后回弹到本节点。
 * 数据来源/去向：配置 module.agentWorkflows + agentGroup → agentWorkflows 队列（上下文内）。
 * 结构说明：用游标（workflowCursor）逐条消费配置，避免重复装配时丢失工作流。
 */

import com.google.adk.agents.BaseAgent;
import com.google.adk.agents.LlmAgent;
import com.google.adk.utils.CollectionUtils;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.armory.AbstractArmorySupport;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.domain.agent.service.armory.node.workflow.LoopAgentNode;
import net.kick.bis.domain.agent.service.armory.node.workflow.ParallelAgentNode;
import net.kick.bis.domain.agent.service.armory.node.workflow.SequentialAgentNode;
import net.kick.bis.types.enums.AgentTypeEnum;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 工作流节点：把配置中的工作流逐个转换为 ADK 组合 Agent 并登记，
 * 再按类型路由到循环/并行/顺序工作流节点
 *
 * <p>职责边界：负责“配置 → 可执行工作流”的转换与登记，不负责组合 Agent 的内部构建。
 * <p>生命周期：Spring 单例（@Service），与三个 workflow 节点构成循环路由（@Lazy 打断循环依赖）。
 * <p>线程安全：无自有状态；游标存在 DynamicContext，按次装配隔离。
 * <p>可变状态：无；队列与游标写入本次上下文。
 */
@Service
public class AgentWorkflowNode extends AbstractArmorySupport {

    @Autowired
    private LoopAgentNode loopAgentNode;

    @Autowired
    private SequentialAgentNode sequentialAgentNode;

    @Autowired
    private ParallelAgentNode parallelAgentNode;

    @Autowired
    private RunnerNode runnerNode;

    /**
     * 把一条工作流配置转换为上下文中的 AgentWorkflow：解析类型、把 subAgents 名称映射为已装配 Agent。
     *
     * @param agentWorkflow 配置中的工作流定义
     * @param dynamicContext 装配上下文（读取 agentGroup）
     * @return 已解析子智能体实例的工作流中间对象
     * @throws RuntimeException 类型非法、agentGroup 为空或子智能体全部无法解析
     */
    private DefaultArmoryFactory.DynamicContext.AgentWorkflow transportAgentWorkflow(AiAgentConfigTableVO.Module.AgentWorkflow agentWorkflow,DefaultArmoryFactory.DynamicContext dynamicContext){
        Map<String, BaseAgent> agentGroup = dynamicContext.getAgentGroup();
        AgentTypeEnum agentTypeEnum = AgentTypeEnum.fromType(agentWorkflow.getType());

        if (Objects.isNull(agentTypeEnum)) throw new RuntimeException("Ai Agent AgentWorkflow 类型错误");

        if (agentGroup==null||agentGroup.isEmpty()) throw new RuntimeException("agentGroup 为空 至少保证有一个实际ai模型被装配");
        Queue<BaseAgent> subAgents = new LinkedList<>();
        List<String> agents = agentWorkflow.getSubAgents();
        for (String agent : agents) {
            BaseAgent baseAgent = agentGroup.get(agent);
            if (Objects.nonNull(baseAgent)){
                subAgents.offer(baseAgent);
            }
        }

        // 防御:子智能体全部解析失败(配置错误/引用不存在)时,禁止产出空的工作流半成品
        if (subAgents.isEmpty()) {
            throw new RuntimeException("Ai Agent 工作流[" + agentWorkflow.getName()
                    + "]没有可用的子智能体,请检查 sub-agents 配置是否与 agents 名称一致");
        }

        return DefaultArmoryFactory.DynamicContext.AgentWorkflow.builder()
                .name(agentWorkflow.getName())
                .description(agentWorkflow.getDescription())
                .type(agentTypeEnum)
                .maxIterations(agentWorkflow.getMaxIterations())
                .subAgents(subAgents)
                .build();
    }

    /**
     * 按游标消费下一条工作流配置并登记；全部消费完后交由 get() 路由到 RunnerNode。
     *
     * @param requestParameter 装配命令
     * @param dynamicContext 装配上下文（读写 workflowCursor 与 agentWorkflows）
     * @return 下一跳执行结果
     * @throws Exception 工作流配置非法时
     * 副作用：无外部 IO。
     */
    @Override
    protected AiAgentRegisterVO doApply(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        log.info("Ai Agent 装配工作方式");
        AiAgentConfigTableVO aiAgentConfigTableVO = requestParameter.getAiAgentConfigTableVO();
        AiAgentConfigTableVO.Module module = aiAgentConfigTableVO.getModule();

        List<AiAgentConfigTableVO.Module.AgentWorkflow> agentWorkflows = module.getAgentWorkflows();
        if (CollectionUtils.isNullOrEmpty(agentWorkflows)){
            log.info("agentWorkflows为空 直接路由");
            return router(requestParameter, dynamicContext);
        }

        // 使用游标消费配置,不修改共享的配置对象(否则重复装配时 workflow 配置会丢失)
        Integer cursor = dynamicContext.getValue("workflowCursor");
        int index = cursor == null ? 0 : cursor;
        if (index < agentWorkflows.size()) {
            AiAgentConfigTableVO.Module.AgentWorkflow agentWorkflow = agentWorkflows.get(index);
            DefaultArmoryFactory.DynamicContext.AgentWorkflow transported = transportAgentWorkflow(agentWorkflow, dynamicContext);
            dynamicContext.getAgentWorkflows().offer(transported);
            dynamicContext.setValue("workflowCursor", index + 1);
        }
        log.info("Ai Agent 工作方式 装配完成");
        return router(requestParameter, dynamicContext);
    }

    /**
     * 根据队首工作流类型选择下一跳；队列为空则直接进入 RunnerNode。
     *
     * @param requestParameter 装配命令（未使用）
     * @param dynamicContext 装配上下文（读取 agentWorkflows 队首）
     * @return Loop/Parallel/Sequential 对应节点，或 RunnerNode
     * @throws RuntimeException 队首为空或类型缺失时
     */
    @Override
    public StrategyHandler<ArmoryCommandEntity, DefaultArmoryFactory.DynamicContext, AiAgentRegisterVO> get(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        Queue<DefaultArmoryFactory.DynamicContext.AgentWorkflow> agentWorkflows = dynamicContext.getAgentWorkflows();
        if (CollectionUtils.isNullOrEmpty(agentWorkflows)) return runnerNode;
        DefaultArmoryFactory.DynamicContext.AgentWorkflow agentWorkflow = agentWorkflows.peek();
        if(Objects.isNull(agentWorkflow)) {
            throw new RuntimeException("AgentWorkflow 为空");
        }
        AgentTypeEnum type = agentWorkflow.getType();

        if (Objects.isNull(type)) throw new RuntimeException("Ai Agent AgentWorkflow 类型错误");


        switch (type){
            case Loop -> {
                return loopAgentNode;
            }
            case Parallel -> {
                return parallelAgentNode;
            }
            case Sequential -> {
                return sequentialAgentNode;
            }
            default -> {
                // TODO(重构): 未知工作流类型静默走 defaultNodeHandler（返回 null 结束链路），装配“看似成功”
                // 却不会注册 runner，问题被推迟到会话期报 NOT_FOUND_AGENT；建议与上面的校验一致，直接抛异常。
                return DefaultArmoryFactory.defaultNodeHandler;
            }

        }
    }
}
