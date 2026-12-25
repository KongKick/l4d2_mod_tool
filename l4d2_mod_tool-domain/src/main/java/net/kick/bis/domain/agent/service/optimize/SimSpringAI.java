package net.kick.bis.domain.agent.service.optimize;

/*
 * 文件职责：把 Spring AI 的 ChatModel/StreamingChatModel 适配为 ADK 的 BaseLlm（同步与流式）。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK 的 BaseLlm/MessageConverter/SpringAIObservabilityHandler、Spring AI ChatModel、Reactor/RxJava。
 * 被谁调用：AgentNode.createAgent 用 new SimSpringAI(chatModel) 包住 ChatModel 后交给 LlmAgent。
 * 数据来源/去向：ADK 请求 → MultimodalMessageConverter → ChatModel → ADK 响应。
 * 结构说明：手工 new 的适配器（每个 Agent 一个），非 Spring Bean。
 */

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.adk.models.BaseLlm;
import com.google.adk.models.BaseLlmConnection;
import com.google.adk.models.LlmRequest;
import com.google.adk.models.LlmResponse;
import com.google.adk.models.springai.error.SpringAIErrorMapper;
import com.google.adk.models.springai.observability.SpringAIObservabilityHandler;
import com.google.adk.models.springai.properties.SpringAIProperties;
import com.google.genai.types.GenerateContentConfig;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupContextKeys;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.StreamingChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.util.StringUtils;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 把 Spring AI 的 ChatModel 适配为 ADK 的 BaseLlm，支持同步与流式生成
 *
 * <p>职责边界：只做协议适配与错误映射，不决定使用哪个模型。
 * <p>生命周期：new 出来挂在 LlmAgent 上，随装配结果长期存活。
 * <p>线程安全：字段 final；ChatModel 是否线程安全取决于具体实现（OpenAiChatModel 通常可并发）。
 * <p>可变状态：无；观测上下文按请求创建。
 */
public class SimSpringAI extends BaseLlm {
    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final ObjectMapper objectMapper;
    private final MultimodalMessageConverter messageConverter;
    private final SpringAIObservabilityHandler observabilityHandler;

    // TODO(重构): 8 个构造器重复初始化 objectMapper/messageConverter/observabilityHandler（且各自 new ObjectMapper），
    // 维护成本高；建议收敛为私有构造 + 静态工厂，并共享同一个转换器实例。
    /**
     * 仅同步模型：模型名从类名推断（可能不准）。
     *
     * @param chatModel Spring AI 会话模型
     */
    public SimSpringAI(ChatModel chatModel) {
        super(extractModelName(chatModel));
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel cannot be null");
        this.streamingChatModel = (chatModel instanceof StreamingChatModel) ? (StreamingChatModel) chatModel : null;
        this.objectMapper = new ObjectMapper();
        this.messageConverter = new MultimodalMessageConverter(objectMapper);
        this.observabilityHandler = new SpringAIObservabilityHandler(createDefaultObservabilityConfig());
    }

    /**
     * 仅同步模型 + 显式模型名。
     *
     * @param chatModel Spring AI 会话模型
     * @param modelName 模型名（ADK 侧展示/路由）
     */
    public SimSpringAI(ChatModel chatModel, String modelName) {
        super(Objects.requireNonNull(modelName, "model name cannot be null"));
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel cannot be null");
        this.streamingChatModel = (chatModel instanceof StreamingChatModel) ? (StreamingChatModel) chatModel : null;
        this.objectMapper = new ObjectMapper();
        this.messageConverter = new MultimodalMessageConverter(objectMapper);
        this.observabilityHandler = new SpringAIObservabilityHandler(createDefaultObservabilityConfig());
    }

    /**
     * 仅流式模型（若同时实现了 ChatModel 则同步也可用）。
     *
     * @param streamingChatModel Spring AI 流式模型
     */
    public SimSpringAI(StreamingChatModel streamingChatModel) {
        super(extractModelName(streamingChatModel));
        this.chatModel = (streamingChatModel instanceof ChatModel) ? (ChatModel) streamingChatModel : null;
        this.streamingChatModel = Objects.requireNonNull(streamingChatModel, "streamingChatModel cannot be null");
        this.objectMapper = new ObjectMapper();
        this.messageConverter = new MultimodalMessageConverter(objectMapper);
        this.observabilityHandler = new SpringAIObservabilityHandler(createDefaultObservabilityConfig());
    }

    /**
     * 仅流式模型 + 显式模型名。
     *
     * @param streamingChatModel Spring AI 流式模型
     * @param modelName 模型名
     */
    public SimSpringAI(StreamingChatModel streamingChatModel, String modelName) {
        super(Objects.requireNonNull(modelName, "model name cannot be null"));
        this.chatModel = (streamingChatModel instanceof ChatModel) ? (ChatModel) streamingChatModel : null;
        this.streamingChatModel = Objects.requireNonNull(streamingChatModel, "streamingChatModel cannot be null");
        this.objectMapper = new ObjectMapper();
        this.messageConverter = new MultimodalMessageConverter(objectMapper);
        this.observabilityHandler = new SpringAIObservabilityHandler(createDefaultObservabilityConfig());
    }

    /**
     * 同时提供同步与流式模型。
     *
     * @param chatModel 同步模型
     * @param streamingChatModel 流式模型
     * @param modelName 模型名
     */
    public SimSpringAI(ChatModel chatModel, StreamingChatModel streamingChatModel, String modelName) {
        super(Objects.requireNonNull(modelName, "model name cannot be null"));
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel cannot be null");
        this.streamingChatModel = Objects.requireNonNull(streamingChatModel, "streamingChatModel cannot be null");
        this.objectMapper = new ObjectMapper();
        this.messageConverter = new MultimodalMessageConverter(objectMapper);
        this.observabilityHandler = new SpringAIObservabilityHandler(createDefaultObservabilityConfig());
    }

    /**
     * 同步 + 流式 + 模型名 + 自定义观测配置。
     *
     * @param chatModel 同步模型
     * @param streamingChatModel 流式模型
     * @param modelName 模型名
     * @param observabilityConfig 观测配置
     */
    public SimSpringAI(
            ChatModel chatModel,
            StreamingChatModel streamingChatModel,
            String modelName,
            SpringAIProperties.Observability observabilityConfig) {
        super(Objects.requireNonNull(modelName, "model name cannot be null"));
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel cannot be null");
        this.streamingChatModel = Objects.requireNonNull(streamingChatModel, "streamingChatModel cannot be null");
        this.objectMapper = new ObjectMapper();
        this.messageConverter = new MultimodalMessageConverter(objectMapper);
        this.observabilityHandler = new SpringAIObservabilityHandler(Objects.requireNonNull(observabilityConfig, "observabilityConfig cannot be null"));
    }

    /**
     * 同步模型 + 模型名 + 自定义观测配置。
     *
     * @param chatModel 同步模型
     * @param modelName 模型名
     * @param observabilityConfig 观测配置
     */
    public SimSpringAI(
            ChatModel chatModel, String modelName, SpringAIProperties.Observability observabilityConfig) {
        super(Objects.requireNonNull(modelName, "model name cannot be null"));
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel cannot be null");
        this.streamingChatModel = (chatModel instanceof StreamingChatModel) ? (StreamingChatModel) chatModel : null;
        this.objectMapper = new ObjectMapper();
        this.messageConverter = new MultimodalMessageConverter(objectMapper);
        this.observabilityHandler = new SpringAIObservabilityHandler(Objects.requireNonNull(observabilityConfig, "observabilityConfig cannot be null"));
    }

    /**
     * 流式模型 + 模型名 + 自定义观测配置。
     *
     * @param streamingChatModel 流式模型
     * @param modelName 模型名
     * @param observabilityConfig 观测配置
     */
    public SimSpringAI(
            StreamingChatModel streamingChatModel,
            String modelName,
            SpringAIProperties.Observability observabilityConfig) {
        super(Objects.requireNonNull(modelName, "model name cannot be null"));
        this.chatModel = (streamingChatModel instanceof ChatModel) ? (ChatModel) streamingChatModel : null;
        this.streamingChatModel = Objects.requireNonNull(streamingChatModel, "streamingChatModel cannot be null");
        this.objectMapper = new ObjectMapper();
        this.messageConverter = new MultimodalMessageConverter(objectMapper);
        this.observabilityHandler = new SpringAIObservabilityHandler(Objects.requireNonNull(observabilityConfig, "observabilityConfig cannot be null"));
    }

    /**
     * 生成内容：stream=true 走流式模型，否则走同步模型。
     *
     * @param llmRequest ADK 请求
     * @param stream 是否流式
     * @return LlmResponse 流；对应模型未配置时返回 Flowable.error
     * 副作用：发起模型网络调用并记录观测指标。
     */
    @Override
    public Flowable<LlmResponse> generateContent(LlmRequest llmRequest, boolean stream) {
        if (stream) {
            if (this.streamingChatModel == null) {
                return Flowable.error(new IllegalStateException("StreamingChatModel is not configured"));
            }

            return generateStreamingContent(llmRequest);
        } else {
            if (this.chatModel == null) {
                return Flowable.error(new IllegalStateException("ChatModel is not configured"));
            }

            return generateContent(llmRequest);
        }
    }

    /**
     * 把 ADK LlmRequest 转换为 Spring AI Prompt，并在存在轮次上下文标签时把 turnId/sessionId 注入 ToolContext。
     *
     * <p>每次请求都从模型默认 options 复制一份，避免并发会话共享同一个 options 时互相覆盖 toolContext；
     * 默认 options 上的本地 MCP 工具回调会随 copy 保留，从而让 FileBackupToolCallback 能拿到当前轮次 ID。
     */
    private Prompt buildPrompt(LlmRequest llmRequest) {
        Prompt prompt = messageConverter.toLlmPrompt(llmRequest);
        Map<String, String> labels = llmRequest.config()
                .flatMap(GenerateContentConfig::labels)
                .orElse(Map.of());
        String turnId = labels.get(ToolBackupContextKeys.LABEL_TURN_ID);
        String sessionId = labels.get(ToolBackupContextKeys.LABEL_SESSION_ID);
        String agentId = labels.get(ToolBackupContextKeys.LABEL_AGENT_ID);
        if (!StringUtils.hasText(turnId) && !StringUtils.hasText(sessionId) && !StringUtils.hasText(agentId)) {
            return prompt;
        }
        ChatOptions defaults = null;
        if (chatModel != null) {
            defaults = chatModel.getDefaultOptions();
        } else if (streamingChatModel instanceof ChatModel model) {
            defaults = model.getDefaultOptions();
        }
        if (!(defaults instanceof ToolCallingChatOptions defaultsTool)) {
            return prompt;
        }
        ToolCallingChatOptions options = defaultsTool.copy();
        Map<String, Object> toolContext = new HashMap<>();
        if (options.getToolContext() != null) {
            toolContext.putAll(options.getToolContext());
        }
        ChatOptions promptOptions = prompt.getOptions();
        if (promptOptions instanceof ToolCallingChatOptions promptTool) {
            if (promptTool.getToolContext() != null) {
                toolContext.putAll(promptTool.getToolContext());
            }
            // ADK 工具分支会显式关闭 Spring AI 内部工具执行；保留该分支的配置，避免破坏 ADK 工具调用语义
            if (promptTool.getToolCallbacks() != null && !promptTool.getToolCallbacks().isEmpty()) {
                options.setToolCallbacks(promptTool.getToolCallbacks());
                options.setInternalToolExecutionEnabled(promptTool.getInternalToolExecutionEnabled());
            }
        }
        if (StringUtils.hasText(turnId)) {
            toolContext.put(ToolBackupContextKeys.TOOL_CONTEXT_TURN_ID, turnId);
        }
        if (StringUtils.hasText(sessionId)) {
            toolContext.put(ToolBackupContextKeys.TOOL_CONTEXT_SESSION_ID, sessionId);
        }
        if (StringUtils.hasText(agentId)) {
            toolContext.put(ToolBackupContextKeys.TOOL_CONTEXT_AGENT_ID, agentId);
        }
        options.setToolContext(toolContext);
        return new Prompt(prompt.getInstructions(), options);
    }

    private Flowable<LlmResponse> generateContent(LlmRequest llmRequest) {
        SpringAIObservabilityHandler.RequestContext context =
                observabilityHandler.startRequest(model(), "chat");

        try {
            Prompt prompt = buildPrompt(llmRequest);
            observabilityHandler.logRequest(prompt.toString(), model());

            ChatResponse chatResponse = chatModel.call(prompt);
            LlmResponse llmResponse = messageConverter.toLlmResponse(chatResponse);

            observabilityHandler.logResponse(extractTextFromResponse(llmResponse), model());

            // Extract token counts if available
            int totalTokens = extractTokenCount(chatResponse);
            int inputTokens = extractInputTokenCount(chatResponse);
            int outputTokens = extractOutputTokenCount(chatResponse);

            observabilityHandler.recordSuccess(context, totalTokens, inputTokens, outputTokens);
            return Flowable.just(llmResponse);
        } catch (Exception e) {
            observabilityHandler.recordError(context, e);
            SpringAIErrorMapper.MappedError mappedError = SpringAIErrorMapper.mapError(e);

            return Flowable.error(new RuntimeException(mappedError.getNormalizedMessage(), e));
        }
    }

    private Flowable<LlmResponse> generateStreamingContent(LlmRequest llmRequest) {
        SpringAIObservabilityHandler.RequestContext context =
                observabilityHandler.startRequest(model(), "streaming");

        return Flowable.create(
                emitter -> {
                    // 单次 LLM 调用的流式状态：累加正式回答与工具调用参数分片；
                    // 流结束时要补发一条 partial=false 的最终事件，ADK 才会结束本轮并把完整回答写入会话历史
                    final StringBuilder fullText = new StringBuilder();
                    final List<ToolCallAccumulator> toolAccumulators = new ArrayList<>();
                    final AtomicReference<Disposable> subscriptionRef = new AtomicReference<>();
                    try {
                        Prompt prompt = buildPrompt(llmRequest);
                        observabilityHandler.logRequest(prompt.toString(), model());

                        Flux<ChatResponse> responseFlux = streamingChatModel.stream(prompt);

                        Disposable disposable = responseFlux.subscribe(
                                chatResponse -> {
                                    if (emitter.isCancelled()) {
                                        return;
                                    }
                                    try {
                                        AssistantMessage message = chatResponse == null
                                                || chatResponse.getResult() == null
                                                ? null
                                                : chatResponse.getResult().getOutput();
                                        if (message == null) {
                                            return;
                                        }
                                        // 推理增量（DeepSeek/OpenAI 兼容协议的 reasoning_content）
                                        String thoughtDelta = MultimodalMessageConverter.extractReasoningContent(message);
                                        // 正式回答增量
                                        String textDelta = message.getText();
                                        boolean hasThought = thoughtDelta != null && !thoughtDelta.isEmpty();
                                        boolean hasText = textDelta != null && !textDelta.isEmpty();
                                        if (hasText) {
                                            fullText.append(textDelta);
                                        }
                                        // 流式工具调用是分片下发的（id/name 只在首片，arguments 逐片追加），先聚合不直接下发
                                        List<AssistantMessage.ToolCall> deltaToolCalls = message.getToolCalls();
                                        if (deltaToolCalls != null && !deltaToolCalls.isEmpty()) {
                                            mergeToolCallDeltas(toolAccumulators, deltaToolCalls);
                                        }
                                        if (hasThought || hasText) {
                                            emitter.onNext(messageConverter.toStreamingPartialResponse(
                                                    hasThought ? thoughtDelta : null,
                                                    hasText ? textDelta : null));
                                        }
                                    } catch (Exception e) {
                                        observabilityHandler.recordError(context, e);
                                        SpringAIErrorMapper.MappedError mappedError = SpringAIErrorMapper.mapError(e);
                                        emitter.onError(new RuntimeException(mappedError.getNormalizedMessage(), e));
                                    }
                                },
                                error -> {
                                    if (emitter.isCancelled()) {
                                        return;
                                    }
                                    observabilityHandler.recordError(context, error);
                                    SpringAIErrorMapper.MappedError mappedError =
                                            SpringAIErrorMapper.mapError(error);
                                    emitter.onError(
                                            new RuntimeException(mappedError.getNormalizedMessage(), error));
                                },
                                () -> {
                                    if (emitter.isCancelled()) {
                                        return;
                                    }
                                    try {
                                        List<AssistantMessage.ToolCall> toolCalls = new ArrayList<>();
                                        for (ToolCallAccumulator accumulator : toolAccumulators) {
                                            AssistantMessage.ToolCall toolCall = accumulator.build();
                                            if (toolCall != null) {
                                                toolCalls.add(toolCall);
                                            }
                                        }
                                        // 补发最终非 partial 事件：完成 ADK 本轮流程并把完整回答/工具调用存入会话
                                        emitter.onNext(messageConverter.toStreamingFinalResponse(
                                                fullText.toString(), toolCalls));
                                        observabilityHandler.recordSuccess(context, 0, 0, 0);
                                        emitter.onComplete();
                                    } catch (Exception e) {
                                        observabilityHandler.recordError(context, e);
                                        SpringAIErrorMapper.MappedError mappedError =
                                                SpringAIErrorMapper.mapError(e);
                                        emitter.onError(
                                                new RuntimeException(mappedError.getNormalizedMessage(), e));
                                    }
                                });
                        subscriptionRef.set(disposable);
                        // 客户端断开或 ADK 取消订阅时，及时取消上游模型流，避免模型继续空跑生成
                        emitter.setCancellable(() -> {
                            Disposable current = subscriptionRef.get();
                            if (current != null && !current.isDisposed()) {
                                current.dispose();
                            }
                        });
                    } catch (Exception e) {
                        observabilityHandler.recordError(context, e);
                        SpringAIErrorMapper.MappedError mappedError = SpringAIErrorMapper.mapError(e);
                        emitter.onError(new RuntimeException(mappedError.getNormalizedMessage(), e));
                    }
                },
                BackpressureStrategy.BUFFER);
    }

    /**
     * 把流式工具调用分片合并到累加器列表。
     * OpenAI 兼容协议的流式 tool_calls 只有首片带 id/name，后续分片只带 arguments 增量。
     */
    private static void mergeToolCallDeltas(List<ToolCallAccumulator> accumulators,
                                            List<AssistantMessage.ToolCall> deltas) {
        for (int i = 0; i < deltas.size(); i++) {
            AssistantMessage.ToolCall delta = deltas.get(i);
            if (delta == null) {
                continue;
            }
            ToolCallAccumulator target = null;
            if (StringUtils.hasText(delta.id())) {
                // 带 id 的片段：按 id 精确匹配；找不到说明是模型发起的新一轮（可能是并行）工具调用，必须新建累加器
                for (ToolCallAccumulator accumulator : accumulators) {
                    if (delta.id().equals(accumulator.id)) {
                        target = accumulator;
                        break;
                    }
                }
                if (target == null) {
                    target = new ToolCallAccumulator();
                    accumulators.add(target);
                }
            } else if (StringUtils.hasText(delta.name())) {
                // 无 id 但带 name：部分网关每个参数续片都会重复 name，按同名匹配已有调用；同名调用只有一个时才复用
                for (ToolCallAccumulator accumulator : accumulators) {
                    if (delta.name().equals(accumulator.name)) {
                        target = accumulator;
                    }
                }
                if (target == null) {
                    target = new ToolCallAccumulator();
                    accumulators.add(target);
                }
            } else {
                // 纯参数续片（无 id 无 name）：按本次分片下标对应的累加器续写；越界时退回最后一个，避免把并行调用错并到第一条
                if (i < accumulators.size()) {
                    target = accumulators.get(i);
                } else if (!accumulators.isEmpty()) {
                    target = accumulators.get(accumulators.size() - 1);
                } else {
                    target = new ToolCallAccumulator();
                    accumulators.add(target);
                }
            }
            target.merge(delta);
        }
    }

    /**
     * 单个流式工具调用的参数累加器。
     */
    private static final class ToolCallAccumulator {
        private String id;
        private String type;
        private String name;
        private final StringBuilder arguments = new StringBuilder();

        private void merge(AssistantMessage.ToolCall delta) {
            if (StringUtils.hasText(delta.id()) && !StringUtils.hasText(this.id)) {
                this.id = delta.id();
            }
            if (StringUtils.hasText(delta.type())) {
                this.type = delta.type();
            }
            if (StringUtils.hasText(delta.name()) && !StringUtils.hasText(this.name)) {
                this.name = delta.name();
            }
            if (delta.arguments() != null) {
                this.arguments.append(delta.arguments());
            }
        }

        private AssistantMessage.ToolCall build() {
            if (!StringUtils.hasText(this.name)) {
                return null;
            }
            // 极端网关可能不返回工具调用 id；生成一个临时 id 让 ADK 与 Spring AI 的调用/结果能配对
            String callId = StringUtils.hasText(this.id)
                    ? this.id
                    : "call_" + UUID.randomUUID().toString().replace("-", "");
            String args = this.arguments.length() == 0 ? "{}" : this.arguments.toString();
            return new AssistantMessage.ToolCall(
                    callId,
                    StringUtils.hasText(this.type) ? this.type : "function",
                    this.name,
                    args);
        }
    }

    /**
     * 不支持 ADK 的 live（双向流式）连接。
     *
     * @param llmRequest ADK 请求（未使用）
     * @return 不会返回
     * @throws UnsupportedOperationException 恒抛出
     */
    @Override
    public BaseLlmConnection connect(LlmRequest llmRequest) {
        throw new UnsupportedOperationException(
                "Live connection is not supported for Spring AI models.");
    }

    private static String extractModelName(Object model) {
        // Spring AI models may not always have a straightforward way to get model name
        // This is a fallback that can be overridden by providing explicit model name
        String className = model.getClass().getSimpleName();
        return className.toLowerCase().replace("chatmodel", "").replace("model", "");
    }

    private SpringAIProperties.Observability createDefaultObservabilityConfig() {
        SpringAIProperties.Observability config = new SpringAIProperties.Observability();
        config.setEnabled(true);
        config.setMetricsEnabled(true);
        config.setIncludeContent(false);
        return config;
    }

    private int extractTokenCount(ChatResponse chatResponse) {
        // Spring AI may include usage metadata in the response
        // This is a simplified implementation - actual token counts depend on provider
        try {
            if (chatResponse.getMetadata() != null && chatResponse.getMetadata().getUsage() != null) {
                return chatResponse.getMetadata().getUsage().getTotalTokens();
            }
        } catch (Exception e) {
            // Ignore errors in token extraction
        }
        return 0;
    }

    private int extractInputTokenCount(ChatResponse chatResponse) {
        try {
            if (chatResponse.getMetadata() != null && chatResponse.getMetadata().getUsage() != null) {
                return chatResponse.getMetadata().getUsage().getPromptTokens();
            }
        } catch (Exception e) {
            // Ignore errors in token extraction
        }
        return 0;
    }

    private int extractOutputTokenCount(ChatResponse chatResponse) {
        try {
            if (chatResponse.getMetadata() != null && chatResponse.getMetadata().getUsage() != null) {
                return chatResponse.getMetadata().getUsage().getCompletionTokens();
            }
        } catch (Exception e) {
            // Ignore errors in token extraction
        }
        return 0;
    }

    private String extractTextFromResponse(LlmResponse response) {
        if (response.content().isPresent() && response.content().get().parts().isPresent()) {
            return response.content().get().parts().get().stream()
                    .map(part -> part.text().orElse(""))
                    .filter(text -> text != null && !text.isEmpty())
                    .findFirst()
                    .orElse("");
        }
        return "";
    }
}
