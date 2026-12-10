package net.kick.bis.domain.workshop.service.translate;

/*
 * 文件职责：自定义 AI 翻译策略，调用任意 OpenAI 兼容的 /chat/completions 接口。
 * 所属层：领域服务层（domain.workshop.service.translate）。
 * 关键依赖：JDK HttpClient、Jackson、WorkshopTranslateSettings。
 * 数据流：WorkshopTranslationService → 本类 → 用户配置的 OpenAI 兼容服务。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import net.kick.bis.domain.network.service.INetworkProxyService;
import net.kick.bis.domain.workshop.adapter.port.IWorkshopTranslateProvider;
import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslateSettings;
import net.kick.bis.types.enums.WorkshopTranslateLanguageEnum;
import net.kick.bis.types.enums.WorkshopTranslateProviderEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 自定义 AI 翻译策略。
 *
 * <p>生命周期：Spring 单例（@Component）。
 * 线程安全：无可变状态；HttpClient / ObjectMapper 均为线程安全对象。
 *
 * <p>持有的可变状态：无。
 */
@Component
public class CustomWorkshopTranslateProvider implements IWorkshopTranslateProvider {

    /** 自定义 AI 识别出“原文已经是目标语言”时返回的标记，本类会把它还原为原文 */
    private static final String SAME_LANGUAGE_MARKER = "__SAME_LANGUAGE__";

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private INetworkProxyService networkProxyService;

    private HttpClient httpClient;

    /** 代理选择器动态读取当前设置；本机回环地址由选择器自动直连 */
    @PostConstruct
    public void initHttpClient() {
        httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(networkProxyService.proxySelector())
                .build();
    }

    @Override
    public WorkshopTranslateProviderEnum provider() {
        return WorkshopTranslateProviderEnum.CUSTOM;
    }

    @Override
    public String translate(String text, WorkshopTranslateSettings settings) throws Exception {
        String baseUrl = StringUtils.trimToEmpty(settings.getCustomBaseUrl());
        String apiKey = StringUtils.trimToEmpty(settings.getCustomApiKey());
        String modelId = StringUtils.trimToEmpty(settings.getCustomModelId());
        if (baseUrl.isBlank()) {
            throw new IllegalArgumentException("自定义 AI 翻译 Base URL 未设置");
        }
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            throw new IllegalArgumentException("自定义 AI 翻译 Base URL 必须以 http:// 或 https:// 开头");
        }
        if (apiKey.isBlank()) {
            throw new IllegalArgumentException("自定义 AI 翻译 API Key 未设置");
        }
        if (modelId.isBlank()) {
            throw new IllegalArgumentException("自定义 AI 翻译模型 ID 未设置");
        }
        WorkshopTranslateLanguageEnum target = settings.getTargetLang();
        if (target == null || target.isAuto()) {
            throw new IllegalArgumentException("自定义 AI 翻译目标语言无效");
        }

        // 兼容 Base URL 末尾带斜杠、以及用户直接粘贴完整 /chat/completions 地址
        String normalizedBaseUrl = baseUrl.replaceAll("/+$", "");
        String endpoint = normalizedBaseUrl.endsWith("/chat/completions")
                ? normalizedBaseUrl
                : normalizedBaseUrl + "/chat/completions";

        Map<String, Object> payload = Map.of(
                "model", modelId,
                "messages", List.of(
                        Map.of("role", "system", "content", buildSystemPrompt(settings)),
                        Map.of("role", "user", "content", "请翻译以下文本：\n" + text)
                ),
                "temperature", 0.2,
                "stream", false
        );
        String body = objectMapper.writeValueAsString(payload);

        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("自定义 AI 翻译接口返回状态码: " + response.statusCode()
                    + "，" + abbreviate(response.body()));
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode error = root.path("error");
        if (error.isObject() && !error.path("message").asText("").isBlank()) {
            throw new IOException("自定义 AI 翻译失败: " + error.path("message").asText());
        }
        JsonNode choices = root.path("choices");
        String translated = choices.isArray() && !choices.isEmpty()
                ? choices.get(0).path("message").path("content").asText("")
                : "";
        if (translated.isBlank()) {
            throw new IOException("自定义 AI 翻译没有返回结果");
        }
        String result = stripWrappingQuotes(translated.trim());
        // 模型按提示词判断原文已是目标语言时，返回原文而不是一段同语言改写
        if (result.contains(SAME_LANGUAGE_MARKER)) {
            return text;
        }
        return result;
    }

    /** 部分模型会给译文加引号，去掉成对的包裹引号，避免显示到界面 */
    private String stripWrappingQuotes(String text) {
        if (text.length() >= 2) {
            char first = text.charAt(0);
            char last = text.charAt(text.length() - 1);
            if ((first == '"' && last == '"') || (first == '“' && last == '”')) {
                return text.substring(1, text.length() - 1).trim();
            }
        }
        return text;
    }

    /**
     * 构造随语言设置变化的系统提示词。
     *
     * <p>原项目固定“翻译成中文”，这里改为读取目标语言；源语言为 auto 时要求模型自行识别。
     */
    private String buildSystemPrompt(WorkshopTranslateSettings settings) {
        WorkshopTranslateLanguageEnum target = settings.getTargetLang();
        WorkshopTranslateLanguageEnum source = settings.getSourceLang();
        StringBuilder prompt = new StringBuilder("你是一位专业的游戏 Mod 翻译助手。请将用户提供的文本翻译成")
                .append(target.getPromptName()).append("。");
        if (source == null || source.isAuto()) {
            prompt.append("源语言请自动识别。");
        } else {
            prompt.append("源语言是").append(source.getPromptName()).append("。");
        }
        prompt.append("保持语义准确、术语一致、语言自然；只返回翻译结果，不要解释、不要添加引号或前后缀。");
        prompt.append("如果用户提供的文本已经是").append(target.getPromptName())
                .append("，不要翻译，只返回标记 ").append(SAME_LANGUAGE_MARKER).append("。");
        return prompt.toString();
    }

    private String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        String trimmed = body.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }
}
