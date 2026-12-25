package net.kick.bis.domain.agent.service.armory.node;

/*
 * 文件职责：运行器节点——用最终 Agent 创建 ADK App/Runner（注入 SqliteSessionService 与上下文压缩配置）并包装成注册对象返回。
 * 所属领域：agent（由 AiAgentConfigService 负责把装配结果写入运行态注册表）。
 * 关键依赖：ADK 的 App/Runner/EventsCompactionConfig/BasePlugin、SqliteSessionService、Spring AI OpenAiChatModel、SpringUtil（按名取插件 Bean）。
 * 被谁调用：AgentWorkflowNode.get 在无待处理工作流时路由到此；本节点是链的终点。
 * 数据来源/去向：DynamicContext.lastAgent + chatModel/openAiApi + 压缩参数 → App → Runner（注入 SQLite 会话服务）→ AiAgentRegisterVO（返回给 ArmoryService）。
 * 结构说明：唯一产生“对外可见结果”的节点；Runner 统一走 App 路线以承载 EventsCompactionConfig，结果由调用方登记到 AgentRuntimeRegistry。
 */

import com.google.adk.agents.BaseAgent;
import com.google.adk.apps.App;
import com.google.adk.plugins.BasePlugin;
import com.google.adk.runner.Runner;
import com.google.adk.summarizer.EventsCompactionConfig;
import com.google.adk.utils.CollectionUtils;
import io.netty.util.internal.StringUtil;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.model.valobj.properties.AiAgentAutoConfigProperties;
import net.kick.bis.domain.agent.service.armory.AbstractArmorySupport;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.domain.agent.service.compaction.AgentCompactionSupport;
import net.kick.bis.domain.agent.service.session.SqliteSessionService;
import net.kick.bis.domain.agent.service.toolbackup.ToolContextPropagationPlugin;
import net.kick.bis.utils.SpringUtil;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 运行器节点：用最终 Agent 创建 ADK Runner（会话服务 = SqliteSessionService），注册为智能体运行对象并结束装配
 *
 * <p>职责边界：负责“Agent → Runner → 注册”的最后一步，不再继续路由。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无状态；注册动作写 Spring 容器（ConcurrentHashMap 语义由容器保证）。
 * <p>可变状态：无；注册结果常驻容器。
 */
@Service
public class RunnerNode extends AbstractArmorySupport {

    /**
     * 全局唯一的 SQLite 会话服务：所有 Runner 共享同一实例，会话按 sessionId 隔离。
     */
    @Autowired
    private SqliteSessionService sqliteSessionService;

    /**
     * 轮次上下文传播插件：始终挂到 Runner，保证写工具备份能拿到当前 turnId/sessionId。
     */
    @Autowired
    private ToolContextPropagationPlugin toolContextPropagationPlugin;

    /**
     * AI Agent 配置属性（含 ai.agent.config.compaction 上下文压缩开关与参数）。
     * required=false：ai.agent.config.enabled=false 时不注册该属性 Bean，此时 RunnerNode 仍需能正常加载。
     */
    @Autowired(required = false)
    private AiAgentAutoConfigProperties aiAgentAutoConfigProperties;

    /**
     * 取上下文中的 lastAgent 创建 Runner 并包装为 AiAgentRegisterVO 返回。
     *
     * @param requestParameter 装配命令（读取 agent 元信息与 runner 配置）
     * @param dynamicContext 装配上下文（读取 lastAgent/agentGroup）
     * @return 装配好的注册对象（链的最终返回）
     * @throws Exception lastAgent 为空等装配异常
     * 副作用：读取 Spring 容器中的插件 Bean；不再向容器动态注册 Bean。
     */
    @Override
    protected AiAgentRegisterVO doApply(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        log.info("Ai Agent 装配操作 - RunnerNode");

        AiAgentConfigTableVO aiAgentConfigTableVO = requestParameter.getAiAgentConfigTableVO();

        AiAgentConfigTableVO.Agent agent = aiAgentConfigTableVO.getAgent();

        String rawAppName = aiAgentConfigTableVO.getAppName();
        String agentId = agent.getAgentId();
        String agentName = agent.getAgentName();
        String agentDesc = agent.getAgentDesc();
        // ADK App.Builder 只接受 [a-zA-Z_][a-zA-Z0-9_]* 的 appName；旧默认值 agent-<id> 会校验失败。
        // 规范化结果同时写入 Runner 与注册对象，保证 ChatService 创建会话时 app_name 与 Runner 一致。
        String appName = AgentCompactionSupport.normalizeAppName(rawAppName, agentId);
        if (!java.util.Objects.equals(rawAppName, appName)) {
            log.warn("智能体 appName 不符合 ADK App 命名规则，已规范化：{} -> {}（agentId={}）", rawAppName, appName, agentId);
        }

        // 获取上下文对象
        BaseAgent lastAgent = dynamicContext.getLastAgent();
        if (Objects.isNull(lastAgent)) {
            throw new RuntimeException("RunnerNode - lastAgent 为空,请检查是否配置了 agent-workflows(至少需要一个工作流作为运行入口)");
        }
        // 会话运行节点（Runner 内注入 SqliteSessionService，会话与事件落 l4d2.db）
        Runner runner = createRunner(requestParameter, dynamicContext, appName);

        // 构建注册对象：appName 以 Runner 实际使用的值为准
        AiAgentRegisterVO aiAgentRegisterVO = AiAgentRegisterVO.builder()
                .agentId(agentId)
                .appName(runner.appName())
                .agentName(agentName)
                .agentDesc(agentDesc)
                .runner(runner)
                .build();

        return aiAgentRegisterVO;
    }

    /**
     * 创建 ADK Runner：统一走 {@link App} 路线，以便把 {@link EventsCompactionConfig} 挂到 Runner。
     *
     * <p>ADK 约束：{@code Runner.Builder.app()} 与 {@code agent()/plugins()/appName()} 互斥，
     * 因此根 Agent、插件列表、appName 都放进 {@link App}，Runner 只注入 {@link SqliteSessionService}。
     *
     * <p>选根 Agent 规则：未配置 runner 或 agentName 为空时用 lastAgent；配置了 agentName 时改用
     * agentGroup 中对应 Agent。无论哪条分支，会话服务都注入 SqliteSessionService（不能退回 InMemoryRunner）。
     *
     * @param requestParameter 装配命令（读取 module.runner 与 chatModel）
     * @param dynamicContext   装配上下文（读取 lastAgent/agentGroup/openAiApi）
     * @param appName          已规范化的合法 appName（必须与 ChatService 创建会话时用的 appName 一致）
     * @return 运行器实例
     * 副作用：无外部 IO；插件以名字从容器获取；压缩开启时构造摘要专用的无工具 ChatModel。
     */
    private Runner createRunner(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext, String appName) {
        AiAgentConfigTableVO.Module.Runner runner = requestParameter.getAiAgentConfigTableVO().getModule().getRunner();

        BaseAgent baseAgent = dynamicContext.getLastAgent();
        List<BasePlugin> basePlugins = new ArrayList<>();

        if (Objects.nonNull(runner) && !StringUtil.isNullOrEmpty(runner.getAgentName())) {
            baseAgent = dynamicContext.getAgentGroup().get(runner.getAgentName());
            if (Objects.isNull(baseAgent)) {
                throw new RuntimeException("RunnerNode - runner.agentName 未匹配到已装配的 Agent: " + runner.getAgentName());
            }

            List<String> pluginNameList = runner.getPluginNameList();
            if (!CollectionUtils.isNullOrEmpty(pluginNameList)) {
                for (String pluginName : pluginNameList) {
                    // 插件名来自配置字符串，拼错只能在运行期抛 BeansException；且无 null 兜底
                    BasePlugin basePlugin = SpringUtil.getBean(pluginName, BasePlugin.class);
                    basePlugins.add(basePlugin);
                }
            }
        }
        // 默认挂载轮次上下文传播插件（配置里重复声明时去重），避免仅配置了 agentName 时才生效
        if (toolContextPropagationPlugin != null && !basePlugins.contains(toolContextPropagationPlugin)) {
            basePlugins.add(toolContextPropagationPlugin);
        }

        EventsCompactionConfig compactionConfig = createCompactionConfig(requestParameter, dynamicContext);
        App app = App.builder()
                .name(appName)
                .rootAgent(baseAgent)
                .plugins(basePlugins)
                .eventsCompactionConfig(compactionConfig)
                .build();

        return Runner.builder()
                .app(app)
                .sessionService(sqliteSessionService)
                .build();
    }

    /**
     * 构造会话上下文压缩配置。
     *
     * <p>为什么需要显式摘要器：ADK Runner 在未传入 summarizer 时会要求根 Agent 必须是 LlmAgent 才能拿到
     * BaseLlm；本项目入口可能是 Sequential/Parallel/Loop 组合 Agent，因此这里直接基于当前 OpenAiApi
     * 构建一个“不挂任何 MCP/技能工具回调”的专用摘要模型，既兼容工作流根 Agent，也避免摘要请求误触发工具调用。
     *
     * @param requestParameter 装配命令（读取模型名）
     * @param dynamicContext   装配上下文（读取 OpenAiApi）
     * @return 压缩配置；未启用时返回 null
     * @throws RuntimeException 启用压缩但缺少模型/接口配置时抛出，尽早暴露配置错误
     */
    private EventsCompactionConfig createCompactionConfig(
            ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) {
        AiAgentAutoConfigProperties.Compaction properties =
                aiAgentAutoConfigProperties == null ? null : aiAgentAutoConfigProperties.getCompaction();
        if (properties == null || !properties.isEnabled()) {
            log.info("上下文压缩未启用，Runner 使用 App 路径但不挂 EventsCompactionConfig");
            return null;
        }

        AiAgentConfigTableVO.Module module = requestParameter.getAiAgentConfigTableVO().getModule();
        AiAgentConfigTableVO.Module.ChatModel chatModelConfig = module == null ? null : module.getChatModel();
        String modelName = chatModelConfig == null ? null : chatModelConfig.getModel();
        if (modelName == null || modelName.isBlank()) {
            throw new RuntimeException("上下文压缩已启用，但缺少 chat-model.model 配置");
        }
        if (dynamicContext.getOpenAiApi() == null) {
            throw new RuntimeException("上下文压缩已启用，但装配上下文中缺少 OpenAiApi");
        }

        // 摘要模型只设置 model，不携带主对话的工具回调，防止摘要阶段触发 tool_calls
        OpenAiChatModel summarizerChatModel = OpenAiChatModel.builder()
                .openAiApi(dynamicContext.getOpenAiApi())
                .defaultOptions(OpenAiChatOptions.builder().model(modelName).build())
                .build();
        EventsCompactionConfig config = AgentCompactionSupport.buildConfig(properties, summarizerChatModel, modelName);
        log.info("上下文压缩已启用：model={} compactionInterval={} overlapSize={} tokenThreshold={} eventRetentionSize={}",
                modelName, config.compactionInterval(), config.overlapSize(),
                config.tokenThreshold(), config.eventRetentionSize());
        return config;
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
