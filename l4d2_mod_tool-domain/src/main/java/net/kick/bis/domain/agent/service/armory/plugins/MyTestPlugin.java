package net.kick.bis.domain.agent.service.armory.plugins;

/*
 * 文件职责：示例 ADK 插件——在用户输入、Agent 调用、模型调用前打印日志。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK 的 BasePlugin/CallbackContext/LlmRequest、Google GenAI 的 Content、RxJava Maybe。
 * 被谁调用：RunnerNode 按配置从容器取 Bean 挂到 InMemoryRunner。
 * 数据来源/去向：不产生数据，仅输出日志。
 * 结构说明：演示性质，无状态。
 */

import com.google.adk.agents.BaseAgent;
import com.google.adk.agents.CallbackContext;
import com.google.adk.agents.InvocationContext;

import com.google.adk.models.LlmRequest;
import com.google.adk.models.LlmResponse;
import com.google.adk.plugins.BasePlugin;

import com.google.genai.types.Content;
import io.reactivex.rxjava3.core.Maybe;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 示例 ADK 插件：在用户输入、智能体调用与模型调用前打印日志
 *
 * <p>职责边界：只观察与打日志，不修改请求/响应（回调后均调用 super）。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无状态，回调可并发执行。
 * <p>可变状态：无。
 */
@Slf4j
@Service
public class MyTestPlugin extends BasePlugin {
    /**
     * Constructs a new plugin with the given name.
     *
     * @param name The name of the plugin.
     */
    public MyTestPlugin(String name) {
        super(name);
    }

    /**
     * 默认构造：插件名固定为 MyTestPlugin（配置中按 bean 名引用）。
     */
    public MyTestPlugin() {
        super("MyTestPlugin");
    }

    /**
     * 用户消息回调：打印用户输入文本。
     *
     * @param invocationContext 调用上下文
     * @param userMessage 用户消息
     * @return 父类回调结果（不修改消息）
     */
    @Override
    public Maybe<Content> onUserMessageCallback(InvocationContext invocationContext, Content userMessage) {
        log.info("用户输入信息:{}", userMessage.text());
        return super.onUserMessageCallback(invocationContext, userMessage);
    }

    /**
     * Agent 执行前回调：打印 Agent 名称。
     *
     * @param agent 即将执行的 Agent
     * @param callbackContext 回调上下文
     * @return 父类回调结果
     */
    @Override
    public Maybe<Content> beforeAgentCallback(BaseAgent agent, CallbackContext callbackContext) {
        String agentName = agent.name();

        log.info("智能体名称:{}", agentName);

        return super.beforeAgentCallback(agent, callbackContext);
    }

    /**
     * 模型调用前回调：打印使用的模型名。
     *
     * @param callbackContext 回调上下文
     * @param llmRequest 模型请求构造器
     * @return 父类回调结果
     */
    @Override
    public Maybe<LlmResponse> beforeModelCallback(CallbackContext callbackContext, LlmRequest.Builder llmRequest) {
        Optional<String> model = llmRequest.build().model();
        log.info("ai 模型:{}", model.orElse(""));

        return super.beforeModelCallback(callbackContext, llmRequest);
    }
}
