package net.kick.bis.domain.workshop.service.translate;

/*
 * 文件职责：Yandex 翻译策略，复刻原项目 LytVPK 的公开翻译接口与源语言检测逻辑。
 * 所属层：领域服务层（domain.workshop.service.translate）。
 * 关键依赖：JDK HttpClient、Jackson、WorkshopTranslateSettings。
 * 数据流：WorkshopTranslationService → 本类 → translate.yandex.net。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import net.kick.bis.domain.network.service.INetworkProxyService;
import net.kick.bis.domain.workshop.adapter.port.IWorkshopTranslateProvider;
import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslateSettings;
import net.kick.bis.types.enums.WorkshopTranslateLanguageEnum;
import net.kick.bis.types.enums.WorkshopTranslateProviderEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;

/**
 * Yandex 翻译策略。
 *
 * <p>生命周期：Spring 单例（@Component）。
 * 线程安全：无可变状态；SecureRandom / HttpClient / ObjectMapper 均为线程安全对象。
 *
 * <p>持有的可变状态：无。
 */
@Component
public class YandexWorkshopTranslateProvider implements IWorkshopTranslateProvider {

    private static final String BASE_URL = "https://translate.yandex.net/api/v1/tr.json";

    /** 与原项目一致的 Android 客户端 UA */
    private static final String USER_AGENT = "ru.yandex.translate/3.20.2024";

    private static final int DETECT_TEXT_MAX_CODE_POINTS = 1000;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private INetworkProxyService networkProxyService;

    private HttpClient httpClient;

    /** 代理选择器动态读取当前设置，切换代理后无需重建客户端 */
    @PostConstruct
    public void initHttpClient() {
        httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(networkProxyService.proxySelector())
                .build();
    }

    private final SecureRandom random = new SecureRandom();

    @Override
    public WorkshopTranslateProviderEnum provider() {
        return WorkshopTranslateProviderEnum.YANDEX;
    }

    @Override
    public String translate(String text, WorkshopTranslateSettings settings) throws Exception {
        WorkshopTranslateLanguageEnum target = settings.getTargetLang();
        if (target == null || target.isAuto() || target.getYandexCode() == null) {
            throw new IllegalArgumentException("Yandex 翻译目标语言无效");
        }

        WorkshopTranslateLanguageEnum source = settings.getSourceLang();
        String sourceCode;
        if (source == null || source.isAuto()) {
            sourceCode = detectLanguage(text);
            // 检测失败时按原项目回退英语，避免 Yandex 拒绝空源语言
            if (sourceCode.isBlank()) {
                sourceCode = "en";
            }
            // 源文本已经是目标语言时不再请求翻译，直接返回原文
            if (sourceCode.equals(target.getYandexCode())) {
                return text;
            }
        } else {
            sourceCode = source.getYandexCode();
            if (sourceCode == null) {
                throw new IllegalArgumentException("Yandex 翻译源语言无效");
            }
        }

        String endpoint = BASE_URL + "/translate?ucid=" + newUcid()
                + "&srv=android&format=text";
        String form = "text=" + URLEncoder.encode(text, StandardCharsets.UTF_8)
                + "&lang=" + URLEncoder.encode(sourceCode + "-" + target.getYandexCode(),
                StandardCharsets.UTF_8);

        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("User-Agent", USER_AGENT)
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Yandex 翻译接口返回状态码: " + response.statusCode()
                    + "，" + abbreviate(response.body()));
        }

        JsonNode root = objectMapper.readTree(response.body());
        int code = root.path("code").asInt(0);
        if (code != 0 && code != 200) {
            String message = root.path("message").asText("");
            throw new IOException(message.isBlank()
                    ? "Yandex 翻译失败，状态码: " + code
                    : "Yandex 翻译失败: " + message);
        }
        JsonNode texts = root.path("text");
        String translated = texts.isArray() && !texts.isEmpty() ? texts.get(0).asText("") : "";
        if (translated.isBlank()) {
            throw new IOException("Yandex 翻译没有返回结果");
        }
        return translated;
    }

    /**
     * 调用 Yandex detect 接口识别源语言。
     *
     * @param text 待检测文本
     * @return 两位语言代码；检测失败返回空字符串
     * 副作用：向 Yandex 发起一次 HTTP GET
     */
    private String detectLanguage(String text) {
        String detectText = trimByCodePoints(text, DETECT_TEXT_MAX_CODE_POINTS);
        String endpoint = BASE_URL + "/detect?id=" + URLEncoder.encode(newUcid() + "-0-0",
                StandardCharsets.UTF_8)
                + "&srv=android&text=" + URLEncoder.encode(detectText, StandardCharsets.UTF_8);

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", USER_AGENT)
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return "";
            }
            JsonNode root = objectMapper.readTree(response.body());
            int code = root.path("code").asInt(0);
            if (code != 0 && code != 200) {
                return "";
            }
            return normalizeDetectedLanguage(root.path("lang").asText(""));
        } catch (Exception e) {
            // 检测只是优化：失败时交给翻译接口按英语处理，不影响主流程
            return "";
        }
    }

    /** 中文统一归并为 zh，其他语言去掉地区后缀并校验两位代码 */
    private String normalizeDetectedLanguage(String lang) {
        if (lang == null) {
            return "";
        }
        String normalized = lang.trim().toLowerCase();
        if (normalized.isBlank() || "auto".equals(normalized)) {
            return "";
        }
        if (normalized.startsWith("zh")) {
            return "zh";
        }
        int dash = normalized.indexOf('-');
        if (dash > 0) {
            normalized = normalized.substring(0, dash);
        }
        int underscore = normalized.indexOf('_');
        if (underscore > 0) {
            normalized = normalized.substring(0, underscore);
        }
        return normalized.length() == 2 ? normalized : "";
    }

    /** 按 Unicode 码点截断，避免把代理对切成半个字符 */
    private String trimByCodePoints(String text, int maxCodePoints) {
        if (text == null) {
            return "";
        }
        int count = text.codePointCount(0, text.length());
        if (count <= maxCodePoints) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, maxCodePoints));
    }

    private String newUcid() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        String trimmed = body.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }
}
