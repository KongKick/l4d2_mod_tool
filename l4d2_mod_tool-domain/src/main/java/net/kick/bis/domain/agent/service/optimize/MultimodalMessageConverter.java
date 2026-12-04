package net.kick.bis.domain.agent.service.optimize;

/*
 * 文件职责：ADK ↔ Spring AI 的消息转换器，支持文本与多模态（图片/音频/文件 URI）并保留工具调用。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK models.springai 的 MessageConverter/ToolConverter/ConfigMapper、Spring AI 消息模型。
 * 被谁调用：SimSpringAI 内部持有并调用（toLlmPrompt / toLlmResponse）。
 * 数据来源/去向：ADK LlmRequest → Spring AI Prompt → ChatModel；响应反向转换。
 * 结构说明：手工 new 的转换器（每个 SimSpringAI 一个），非 Spring Bean。
 */

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.adk.models.LlmRequest;
import com.google.adk.models.LlmResponse;
import com.google.adk.models.springai.ConfigMapper;
import com.google.adk.models.springai.MessageConversionException;
import com.google.adk.models.springai.MessageConverter;
import com.google.adk.models.springai.ToolConverter;
import com.google.genai.types.Content;
import com.google.genai.types.FunctionCall;
import com.google.genai.types.Part;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.util.CollectionUtils;
import org.springframework.util.MimeType;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * ADK 与 Spring AI 的消息转换器：支持文本与多模态内容（图片、音频等），并保留工具调用
 *
 * <p>职责边界：只做消息/工具/配置的形态转换，不发起模型调用。
 * <p>生命周期：随 SimSpringAI 构造创建，长存活。
 * <p>线程安全：字段 final，ObjectMapper/ToolConverter 无共享可变状态，可并发调用。
 * <p>可变状态：无。
 */
public class MultimodalMessageConverter extends MessageConverter {

    private static final TypeReference<Map<String, Object>> MAP_TYPE_REFERENCE =
            new TypeReference<>() {};

    private final ObjectMapper objectMapper;
    private final ToolConverter toolConverter;
    private final ConfigMapper configMapper;

    /**
     * @param objectMapper JSON 序列化器（工具参数与描述的转换共用）
     */
    public MultimodalMessageConverter(ObjectMapper objectMapper) {
        super(objectMapper);
        this.objectMapper = objectMapper;
        this.toolConverter = new ToolConverter();
        this.configMapper = new ConfigMapper();
    }

    /**
     * 将 ADK 的 LlmRequest 转换为 Spring AI 的 Prompt。
     * 系统指令与非 system 角色内容中的 system 文本会合并为单条 SystemMessage。
     *
     * @param llmRequest 待转换的 ADK 请求
     * @return Spring AI 的 Prompt（已挂载工具回调与模型配置）
     * @throws IllegalStateException 遇到未知角色时
     */
    public Prompt toLlmPrompt(LlmRequest llmRequest) {
        List<Message> messages = new ArrayList<>();
        List<String> allSystemMessages = new ArrayList<>();

        // 从 LlmRequest 中收集系统指令
        allSystemMessages.addAll(llmRequest.getSystemInstructions());

        // 从 Content 对象中收集系统消息
        List<Message> nonSystemMessages = new ArrayList<>();
        for (Content content : llmRequest.contents()) {
            String role = content.role().orElse("user").toLowerCase();
            if ("system".equals(role)) {
                // 从系统内容中提取文本，并添加到合并后的系统消息中
                StringBuilder systemText = new StringBuilder();
                for (Part part : content.parts().orElse(List.of())) {
                    if (part.text().isPresent()) {
                        systemText.append(part.text().get());
                    }
                }
                if (systemText.length() > 0) {
                    allSystemMessages.add(systemText.toString());
                }
            } else {
                // 正常处理非系统消息
                nonSystemMessages.addAll(toSpringAiMessages(content));
            }
        }

        // 如果存在系统内容，则创建一条合并后的 SystemMessage
        if (!allSystemMessages.isEmpty()) {
            String combinedSystemMessage = String.join("\n\n", allSystemMessages);
            messages.add(new SystemMessage(combinedSystemMessage));
        }

        // 添加所有非系统消息
        messages.addAll(nonSystemMessages);

        // 将配置转换为 ChatOptions
        ChatOptions chatOptions = configMapper.toSpringAiChatOptions(llmRequest.config());

        // 将 ADK 工具转换为 Spring AI 的 ToolCallback，并添加到 ChatOptions 中
        if (llmRequest.tools() != null && !llmRequest.tools().isEmpty()) {
            List<ToolCallback> toolCallbacks = toolConverter.convertToSpringAiTools(llmRequest.tools());
            if (!toolCallbacks.isEmpty()) {
                // 创建包含工具的新 ChatOptions
                ToolCallingChatOptions.Builder optionsBuilder = ToolCallingChatOptions.builder();

                // 始终设置工具回调
                optionsBuilder.toolCallbacks(toolCallbacks);

                // 如果已有聊天选项属性，则进行复制
                if (chatOptions != null) {
                    // 从现有 ChatOptions 中复制所有相关属性
                    if (chatOptions.getTemperature() != null) {
                        optionsBuilder.temperature(chatOptions.getTemperature());
                    }
                    if (chatOptions.getMaxTokens() != null) {
                        optionsBuilder.maxTokens(chatOptions.getMaxTokens());
                    }
                    if (chatOptions.getTopP() != null) {
                        optionsBuilder.topP(chatOptions.getTopP());
                    }
                    if (chatOptions.getTopK() != null) {
                        optionsBuilder.topK(chatOptions.getTopK());
                    }
                    if (chatOptions.getStopSequences() != null) {
                        optionsBuilder.stopSequences(chatOptions.getStopSequences());
                    }
                    // 如果存在则复制模型名称
                    if (chatOptions.getModel() != null) {
                        optionsBuilder.model(chatOptions.getModel());
                    }
                    // 如果存在则复制频率惩罚
                    if (chatOptions.getFrequencyPenalty() != null) {
                        optionsBuilder.frequencyPenalty(chatOptions.getFrequencyPenalty());
                    }
                    // 如果存在则复制存在惩罚
                    if (chatOptions.getPresencePenalty() != null) {
                        optionsBuilder.presencePenalty(chatOptions.getPresencePenalty());
                    }
                }

                chatOptions = optionsBuilder.build();
            }
        }

        return new Prompt(messages, chatOptions);
    }

    /**
     * 从 ADK 工具中获取工具注册表，用于内部跟踪。
     *
     * @param llmRequest 包含工具的 ADK 请求
     * @return 用于跟踪可用工具的工具元数据映射
     */
    public Map<String, ToolConverter.ToolMetadata> getToolRegistry(LlmRequest llmRequest) {        return toolConverter.createToolRegistry(llmRequest.tools());
    }

    /**
     * 将 ADK 的 Content 转换为 Spring AI 的 Message。
     *
     * @param content 待转换的 ADK 内容
     * @return Spring AI 消息列表
     */
    private List<Message> toSpringAiMessages(Content content) {
        String role = content.role().orElse("user").toLowerCase();

        return switch (role) {
            case "user" -> handleUserContent(content);
            case "model", "assistant" -> List.of(handleAssistantContent(content));
            case "system" -> List.of(handleSystemContent(content));
            default -> throw new IllegalStateException("Unexpected role: " + role);
        };
    }

    private List<Message> handleUserContent(Content content) {
        StringBuilder textBuilder = new StringBuilder();
        List<ToolResponseMessage> toolResponseMessages = new ArrayList<>();
        List<Media> mediaList = new ArrayList<>();

        for (Part part : content.parts().orElse(List.of())) {
            if (part.text().isPresent()) {
                textBuilder.append(part.text().get());
            } else if (part.functionResponse().isPresent()) {
                // TODO: Spring AI 1.1.0 的 ToolResponseMessage 构造器是受保护的
                // 目前暂时跳过用户消息中的工具响应
                // 待 Spring AI 提供用于创建 ToolResponseMessage 的公开 API 后，
                // 将在后续更新中解决此问题
            } else if (part.inlineData().isPresent()) {
                // 处理内联媒体数据（图片、音频、视频等）
                com.google.genai.types.Blob blob = part.inlineData().get();
                if (blob.mimeType().isPresent() && blob.data().isPresent()) {
                    try {
                        MimeType mimeType = MimeType.valueOf(blob.mimeType().get());
                        // 使用 ByteArrayResource 从内联数据创建 Media 对象
                        org.springframework.core.io.ByteArrayResource resource =
                                new org.springframework.core.io.ByteArrayResource(blob.data().get());
                        mediaList.add(new Media(mimeType, resource));
                    } catch (Exception e) {
                        // TODO(重构): 转换层直接用 System.err 输出，绕过日志体系（无级别、无上下文、无法关闭）；
                        // 建议改用 SLF4J 并携带 mimeType 等关键字段。
                        // 记录警告并继续处理其他部分
                        // 在生产环境中，应考虑使用合适的日志框架
                        System.err.println(
                                "Warning: Failed to parse media mime type: " + blob.mimeType().get());
                    }
                }
            } else if (part.fileData().isPresent()) {
                // 处理基于文件的媒体（URI 引用）
                com.google.genai.types.FileData fileData = part.fileData().get();
                if (fileData.mimeType().isPresent() && fileData.fileUri().isPresent()) {
                    try {
                        MimeType mimeType = MimeType.valueOf(fileData.mimeType().get());
                        // 从文件 URI 创建 Media 对象
                        URI uri = URI.create(fileData.fileUri().get());
                        mediaList.add(new Media(mimeType, uri));
                    } catch (Exception e) {
                        // 同上：无统一日志，解析失败的 URI 会被静默丢弃
                        System.err.println(
                                "Warning: Failed to parse media mime type: " + fileData.mimeType().get());
                    }
                }
            }
        }

        List<Message> messages = new ArrayList<>();
        // 创建包含文本的 UserMessage
        // TODO: 媒体附件支持 - 在 Spring AI 1.1.0 中，带媒体参数的 UserMessage 构造器是私有的
        // 目前仅支持文本内容 修复媒体文件支持
        messages.add(UserMessage.builder().text(textBuilder.toString()).media(mediaList).build());
        messages.addAll(toolResponseMessages);


        return messages;
    }

    private AssistantMessage handleAssistantContent(Content content) {
        StringBuilder textBuilder = new StringBuilder();
        List<AssistantMessage.ToolCall> toolCalls = new ArrayList<>();

        for (Part part : content.parts().orElse(List.of())) {
            if (part.text().isPresent()) {
                textBuilder.append(part.text().get());
            } else if (part.functionCall().isPresent()) {
                FunctionCall functionCall = part.functionCall().get();
                toolCalls.add(
                        new AssistantMessage.ToolCall(
                                functionCall
                                        .id()
                                        .orElseThrow(() -> new IllegalStateException("Function call ID is missing")),
                                "function",
                                functionCall
                                        .name()
                                        .orElseThrow(() -> new IllegalStateException("Function call name is missing")),
                                toJson(functionCall.args().orElse(Map.of()))));
            }
        }

        String text = textBuilder.toString();
        if (toolCalls.isEmpty()) {
            return new AssistantMessage(text);
        } else {
            return AssistantMessage.builder().content(text).toolCalls(toolCalls).build();
        }
    }

    private SystemMessage handleSystemContent(Content content) {
        StringBuilder textBuilder = new StringBuilder();
        for (Part part : content.parts().orElse(List.of())) {
            if (part.text().isPresent()) {
                textBuilder.append(part.text().get());
            }
        }
        return new SystemMessage(textBuilder.toString());
    }

    /**
     * 将 Spring AI 的 ChatResponse 转换为 ADK 的 LlmResponse（非流式）。
     *
     * @param chatResponse 待转换的 Spring AI 响应
     * @return ADK 的 LlmResponse（turnComplete=true）
     */
    public LlmResponse toLlmResponse(ChatResponse chatResponse) {
        return toLlmResponse(chatResponse, false);
    }

    /**
     * 在流式上下文中将 Spring AI 的 ChatResponse 转换为 ADK 的 LlmResponse。
     *
     * @param chatResponse 待转换的 Spring AI 响应
     * @param isStreaming 是否为流式响应的一部分
     * @return ADK 的 LlmResponse（含 partial / turnComplete 标记）
     */
    public LlmResponse toLlmResponse(ChatResponse chatResponse, boolean isStreaming) {
        if (chatResponse == null || CollectionUtils.isEmpty(chatResponse.getResults())) {
            return LlmResponse.builder().build();
        }

        Generation generation = chatResponse.getResult();
        AssistantMessage assistantMessage = generation.getOutput();

        Content content = convertAssistantMessageToContent(assistantMessage);

        // 对于流式响应，检查其是否为部分响应
        boolean isPartial = isStreaming && isPartialResponse(assistantMessage);
        boolean isTurnComplete = !isStreaming || isTurnCompleteResponse(chatResponse);

        return LlmResponse.builder()
                .content(content)
                .partial(isPartial)
                .turnComplete(isTurnComplete)
                .build();
    }

    // TODO(重构): 仅按“末尾是否 .!?换行”判断部分响应，中文/代码/JSON 回复几乎永远命中“部分”，
    // 会把完整结果标记为 partial；建议改用流结束标志或 finishReason，而非文本启发式。
    /** 判断助手消息在流式传输中是否为部分响应。 */
    private boolean isPartialResponse(AssistantMessage message) {
        // 检查消息内容是否不完整（例如：句子中途截断、存在待处理的工具调用）
        if (message.getText() != null && !message.getText().isEmpty()) {
            String text = message.getText().trim();
            // 简单的启发式判断：如果文本末尾没有标点符号，则可能是部分响应
            if (!text.endsWith(".")
                    && !text.endsWith("!")
                    && !text.endsWith("?")
                    && !text.endsWith("\n")
                    && message.getToolCalls().isEmpty()) {
                return true;
            }
        }

        // 如果存在工具调用，通常不算部分响应（工具调用是离散的）
        return false;
    }

    /** 判断聊天响应是否表示本轮对话已结束。 */
    private boolean isTurnCompleteResponse(ChatResponse response) {
        // 在 Spring AI 中，可以通过结束原因或其他元数据进行判断
        // 目前在没有明确的相反指示时，默认本轮对话已结束
        Generation generation = response.getResult();
        if (generation != null && generation.getMetadata() != null) {
            // 检查是否存在表示已完成的结束原因
            String finishReason = generation.getMetadata().getFinishReason();
            return finishReason == null
                    || "stop".equals(finishReason)
                    || "tool_calls".equals(finishReason);
        }
        return true;
    }

    private Content convertAssistantMessageToContent(AssistantMessage assistantMessage) {
        List<Part> parts = new ArrayList<>();

        // 添加文本内容
        if (assistantMessage.getText() != null && !assistantMessage.getText().isEmpty()) {
            parts.add(Part.fromText(assistantMessage.getText()));
        }

        // 添加工具调用
        for (AssistantMessage.ToolCall toolCall : assistantMessage.getToolCalls()) {
            if ("function".equals(toolCall.type())) {
                try {
                    Map<String, Object> args =
                            objectMapper.readValue(toolCall.arguments(), MAP_TYPE_REFERENCE);

                    // 创建包含 ID、名称和参数的 FunctionCall，以保留工具调用 ID
                    FunctionCall functionCall =
                            FunctionCall.builder().id(toolCall.id()).name(toolCall.name()).args(args).build();

                    // 创建包含 FunctionCall 的 Part（保留 ID）
                    parts.add(Part.builder().functionCall(functionCall).build());
                } catch (JsonProcessingException e) {
                    throw MessageConversionException.jsonParsingFailed("tool call arguments", e);
                }
            }
        }

        return Content.builder().role("model").parts(parts).build();
    }

    private String toJson(Object object) {
        try {
            return objectMapper.writeValueAsString(object);
        } catch (JsonProcessingException e) {
            throw MessageConversionException.jsonParsingFailed("object serialization", e);
        }
    }
}
