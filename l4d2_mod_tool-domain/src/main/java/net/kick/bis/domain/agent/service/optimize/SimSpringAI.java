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
import com.google.adk.models.springai.MessageConverter;
import com.google.adk.models.springai.error.SpringAIErrorMapper;
import com.google.adk.models.springai.observability.SpringAIObservabilityHandler;
import com.google.adk.models.springai.properties.SpringAIProperties;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.StreamingChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.Objects;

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
    private final MessageConverter messageConverter;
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

    private Flowable<LlmResponse> generateContent(LlmRequest llmRequest) {
        SpringAIObservabilityHandler.RequestContext context =
                observabilityHandler.startRequest(model(), "chat");

        try {
            Prompt prompt = messageConverter.toLlmPrompt(llmRequest);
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
                    try {
                        Prompt prompt = messageConverter.toLlmPrompt(llmRequest);
                        observabilityHandler.logRequest(prompt.toString(), model());

                        Flux<ChatResponse> responseFlux = streamingChatModel.stream(prompt);

                        responseFlux
                                .doOnError(
                                        error -> {
                                            observabilityHandler.recordError(context, error);
                                            SpringAIErrorMapper.MappedError mappedError =
                                                    SpringAIErrorMapper.mapError(error);
                                            emitter.onError(
                                                    new RuntimeException(mappedError.getNormalizedMessage(), error));
                                        })
                                .subscribe(
                                        chatResponse -> {
                                            try {
                                                // Use enhanced streaming-aware conversion
                                                LlmResponse llmResponse =
                                                        messageConverter.toLlmResponse(chatResponse, true);
                                                emitter.onNext(llmResponse);
                                            } catch (Exception e) {
                                                observabilityHandler.recordError(context, e);
                                                SpringAIErrorMapper.MappedError mappedError =
                                                        SpringAIErrorMapper.mapError(e);
                                                emitter.onError(
                                                        new RuntimeException(mappedError.getNormalizedMessage(), e));
                                            }
                                        },
                                        error -> {
                                            observabilityHandler.recordError(context, error);
                                            SpringAIErrorMapper.MappedError mappedError =
                                                    SpringAIErrorMapper.mapError(error);
                                            emitter.onError(
                                                    new RuntimeException(mappedError.getNormalizedMessage(), error));
                                        },
                                        () -> {
                                            // Record success for streaming completion
                                            observabilityHandler.recordSuccess(context, 0, 0, 0);
                                            emitter.onComplete();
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
