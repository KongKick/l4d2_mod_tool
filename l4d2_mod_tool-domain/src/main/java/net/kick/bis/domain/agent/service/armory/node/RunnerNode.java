package net.kick.bis.domain.agent.service.armory.node;

/*
 * 文件职责：运行器节点——用最终 Agent 创建 InMemoryRunner，包装成注册对象并动态注册到 Spring 容器。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK 的 InMemoryRunner/BasePlugin、SpringUtil（静态取插件 Bean 与动态注册）。
 * 被谁调用：AgentWorkflowNode.get 在无待处理工作流时路由到此；本节点是链的终点。
 * 数据来源/去向：DynamicContext.lastAgent → InMemoryRunner → Spring 容器 Bean（bean 名 = agentId）。
 * 结构说明：唯一产生“对外可见结果”的节点（注册 bean），也是装配链的结束点。
 */

import com.google.adk.agents.BaseAgent;
import com.google.adk.plugins.BasePlugin;
import com.google.adk.runner.InMemoryRunner;
import com.google.adk.utils.CollectionUtils;
import io.netty.util.internal.StringUtil;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.armory.AbstractArmorySupport;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.utils.SpringUtil;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 运行器节点：用最终 Agent 创建 InMemoryRunner，注册为智能体运行对象并结束装配
 *
 * <p>职责边界：负责“Agent → Runner → 注册”的最后一步，不再继续路由。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无状态；注册动作写 Spring 容器（ConcurrentHashMap 语义由容器保证）。
 * <p>可变状态：无；注册结果常驻容器。
 */
@Service
public class RunnerNode extends AbstractArmorySupport {

    /**
     * 取上下文中的 lastAgent 创建 Runner，并以 agentId 为 bean 名动态注册。
     *
     * @param requestParameter 装配命令（读取 agent 元信息与 runner 配置）
     * @param dynamicContext 装配上下文（读取 lastAgent/agentGroup）
     * @return 注册的 AiAgentRegisterVO（链的最终返回）
     * @throws Exception lastAgent 为空等装配异常
     * 副作用：向 Spring 容器动态注册/覆盖 Bean。
     */
    @Override
    protected AiAgentRegisterVO doApply(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        log.info("Ai Agent 装配操作 - RunnerNode");

        AiAgentConfigTableVO aiAgentConfigTableVO = requestParameter.getAiAgentConfigTableVO();

        AiAgentConfigTableVO.Agent agent = aiAgentConfigTableVO.getAgent();

        String appName = aiAgentConfigTableVO.getAppName();
        String agentId = agent.getAgentId();
        String agentName = agent.getAgentName();
        String agentDesc = agent.getAgentDesc();

        // 获取上下文对象
        BaseAgent lastAgent = dynamicContext.getLastAgent();
        if (Objects.isNull(lastAgent)) {
            throw new RuntimeException("RunnerNode - lastAgent 为空,请检查是否配置了 agent-workflows(至少需要一个工作流作为运行入口)");
        }
        // 会话运行节点
//        InMemoryRunner runner = new InMemoryRunner(lastAgent, appName);
        InMemoryRunner runner = createRunner(requestParameter, dynamicContext, appName);

        // 构建注册对象
        AiAgentRegisterVO aiAgentRegisterVO = AiAgentRegisterVO.builder()
                .agentId(agentId)
                .appName(appName)
                .agentName(agentName)
                .agentDesc(agentDesc)
                .runner(runner)
                .build();

        // TODO(重构): 通过静态 SpringUtil 动态注册 Bean，把“装配结果”藏在容器里，配合 DefaultArmoryFactory
        // 的静态取用形成隐式契约（bean 名 = agentId）；建议改为显式注册表并注入到 ChatService。
        SpringUtil.registerBean(agentId,aiAgentRegisterVO);
        return aiAgentRegisterVO;
    }

    /**
     * 创建 InMemoryRunner：未配置 runner 时用 lastAgent；配置了 agentName 时改用 agentGroup 中对应 Agent，
     * 并按 pluginNameList 从容器取插件。
     *
     * @param requestParameter 装配命令（读取 module.runner）
     * @param dynamicContext 装配上下文（读取 lastAgent/agentGroup）
     * @param appName 应用名（ADK 会话命名空间）
     * @return 运行器实例
     * 副作用：无外部 IO；插件以名字从容器获取。
     */
    private InMemoryRunner createRunner(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext,String appName){
        AiAgentConfigTableVO.Module.Runner runner = requestParameter.getAiAgentConfigTableVO().getModule().getRunner();
        if (Objects.isNull(runner)){
            return new InMemoryRunner(dynamicContext.getLastAgent(),appName);
        }

        String agentName = runner.getAgentName();
        if (StringUtil.isNullOrEmpty(agentName)){
            return new InMemoryRunner(dynamicContext.getLastAgent(),appName);
        }
        BaseAgent baseAgent = dynamicContext.getAgentGroup().get(agentName);

        List<String> pluginNameList = runner.getPluginNameList();
        List<BasePlugin> basePlugins;
        if (CollectionUtils.isNullOrEmpty(pluginNameList)){
            basePlugins = Collections.emptyList();
        }else {
            basePlugins = new ArrayList<>();
            for (String pluginName : pluginNameList) {
                // 插件名来自配置字符串，拼错只能在运行期抛 BeansException；且无 null 兜底
                BasePlugin basePlugin = SpringUtil.getBean(pluginName, BasePlugin.class);
                basePlugins.add(basePlugin);
            }
        }
        return new InMemoryRunner(baseAgent,appName,basePlugins);
    }

    /**
     * 链终点：交给默认结束处理器（返回 null）。
     *
     * @param requestParameter 装配命令（未使用）
     * @param dynamicContext 装配上下文（未使用）
     * @return 默认结束处理器
     */
    @Override
    public StrategyHandler<ArmoryCommandEntity, DefaultArmoryFactory.DynamicContext, AiAgentRegisterVO> get(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        return DefaultArmoryFactory.defaultNodeHandler;
    }
}
