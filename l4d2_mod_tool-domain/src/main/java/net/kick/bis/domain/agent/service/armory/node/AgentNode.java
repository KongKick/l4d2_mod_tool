package net.kick.bis.domain.agent.service.armory.node;

/*
 * 文件职责：智能体节点——把配置中的每个 Agent 构建为 ADK LlmAgent 并登记/更新 lastAgent。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK 的 LlmAgent、SimSpringAI（把 Spring AI ChatModel 适配为 ADK 模型）。
 * 被谁调用：ChatModelNode.get 指定为下一跳。
 * 数据来源/去向：配置 module.agents + 上一步的 ChatModel → agentGroup（name → BaseAgent）。
 * 结构说明：单次遍历构建，无持久化。
 */

import com.google.adk.agents.LlmAgent;
import com.google.adk.models.springai.SpringAI;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.armory.AbstractArmorySupport;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.domain.agent.service.optimize.SimSpringAI;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 智能体节点：按配置批量构建 LlmAgent 并登记到上下文，随后进入工作流装配
 *
 * <p>职责边界：只负责单个 Agent 的构建与登记，不处理工作流组合。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无状态；登记动作写入本次 DynamicContext。
 * <p>可变状态：无自有状态。
 */
@Service
public class AgentNode extends AbstractArmorySupport {

    @Autowired
    private AgentWorkflowNode agentWorkflowNode;

    /**
     * 逐个构建 LlmAgent，写入 agentGroup 并把 lastAgent 指向最后一个。
     *
     * @param requestParameter 装配命令
     * @param dynamicContext 装配上下文（读取 chatModel，写入 agentGroup/lastAgent）
     * @return 下一跳执行结果
     * @throws Exception 下游节点异常
     * 副作用：无外部 IO。
     */
    @Override
    protected AiAgentRegisterVO doApply(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        log.info("装配 Ai Agent");
        AiAgentConfigTableVO aiAgentConfigTableVO = requestParameter.getAiAgentConfigTableVO();

        ChatModel chatModel = dynamicContext.getChatModel();

        AiAgentConfigTableVO.Module module = aiAgentConfigTableVO.getModule();

        List<AiAgentConfigTableVO.Module.Agent> agents = module.getAgents();

        // 未配置 agents 时这里会对 null 直接遍历抛 NPE；依赖配置约定“至少一个 agent”
        for (AiAgentConfigTableVO.Module.Agent agent : agents) {
            LlmAgent llmAgent = createAgent(agent, chatModel);
            dynamicContext.getAgentGroup().put(agent.getName(),llmAgent);
            dynamicContext.setLastAgent(llmAgent);
        }

        log.info("Ai Agent 装配完成");
        return router(requestParameter,dynamicContext);
    }

    /**
     * 构建单个 ADK LlmAgent；模型侧包一层 SimSpringAI，把 Spring AI ChatModel 适配为 ADK BaseLlm。
     *
     * @param agent 配置中的 Agent 定义（name/description/instruction/outputKey）
     * @param chatModel 上一步装配的 Spring AI 会话模型
     * @return 可参与工作流组合的 LlmAgent
     */
    private LlmAgent createAgent(AiAgentConfigTableVO.Module.Agent agent,ChatModel chatModel){
        return LlmAgent.builder()
                .model(new SimSpringAI(chatModel))
                .name(agent.getName())
                .description(agent.getDescription())
                .instruction(agent.getInstruction())
                .outputKey(agent.getOutputKey())
                .build();
    }

    /**
     * @param requestParameter 装配命令（未使用）
     * @param dynamicContext 装配上下文（未使用）
     * @return 下一跳节点 AgentWorkflowNode
     */
    @Override
    public StrategyHandler<ArmoryCommandEntity, DefaultArmoryFactory.DynamicContext, AiAgentRegisterVO> get(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        return agentWorkflowNode;
    }
}
