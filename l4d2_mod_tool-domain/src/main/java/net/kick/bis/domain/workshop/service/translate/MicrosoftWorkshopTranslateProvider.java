package net.kick.bis.domain.workshop.service.translate;

/*
 * 文件职责：Microsoft Translator 翻译策略，复刻原项目 LytVPK 的匿名 Android 客户端签名请求。
 * 所属层：领域服务层（domain.workshop.service.translate）。
 * 关键依赖：JDK HttpClient、Jackson、WorkshopTranslateSettings。
 * 数据流：WorkshopTranslationService → 本类 → api.cognitive.microsofttranslator.com。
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

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Microsoft Translator 翻译策略。
 *
 * <p>生命周期：Spring 单例（@Component）。
 * 线程安全：无可变状态；HttpClient / ObjectMapper 均为线程安全对象。
 *
 * <p>持有的可变状态：无。
 */
@Component
public class MicrosoftWorkshopTranslateProvider implements IWorkshopTranslateProvider {

    private static final String BASE_URL = "https://api.cognitive.microsofttranslator.com";

    /** 与原项目一致的 Android 客户端 UA */
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/127.0.0.0 Safari/537.36";

    /**
     * 单次请求的目标字符数。
     *
     * <p>实测同一段文本在不同时间会得到不同结果：2904 字符的描述有时返回 429，
     * 隔一段时间又能整段成功；1001 字符稳定通过，1050 字符在同一窗口内失败。
     * 说明客户端 key 的限流状态随时间变化，大请求更容易触发，因此按 900 切段，
     * 把单次请求控制在稳定区间内，失败时再由服务层重试。
     */
    private static final int MAX_TEXT_LENGTH = 900;

    /** 原项目使用的非官方 Android 客户端 HMAC 私钥 */
    private static final byte[] PRIVATE_KEY = {
            (byte) 0xa2, 0x29, 0x3a, 0x3d, (byte) 0xd0, (byte) 0xdd, 0x32, 0x73,
            (byte) 0x97, 0x7a, 0x64, (byte) 0xdb, (byte) 0xc2, (byte) 0xf3, 0x27, (byte) 0xf5,
            (byte) 0xd7, (byte) 0xbf, (byte) 0x87, (byte) 0xd9, 0x45, (byte) 0x9d, (byte) 0xf0, 0x5a,
            0x09, 0x66, (byte) 0xc6, 0x30, (byte) 0xc6, 0x6a, (byte) 0xaa, (byte) 0x84,
            (byte) 0x9a, 0x41, (byte) 0xaa, (byte) 0x94, 0x3a, (byte) 0xa8, (byte) 0xd5, 0x1a,
            0x6e, 0x4d, (byte) 0xaa, (byte) 0xc9, (byte) 0xa3, 0x70, 0x12, 0x35,
            (byte) 0xc7, (byte) 0xeb, 0x12, (byte) 0xf6, (byte) 0xe8, 0x23, 0x07, (byte) 0x9e,
            0x47, 0x10, (byte) 0x95, (byte) 0x91, (byte) 0x88, 0x55, (byte) 0xd8, 0x17
    };

    private static final DateTimeFormatter SIGNATURE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss'GMT'", Locale.ENGLISH)
                    .withZone(ZoneOffset.UTC);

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
        return WorkshopTranslateProviderEnum.MICROSOFT;
    }

    @Override
    public int maxTextLength() {
        return MAX_TEXT_LENGTH;
    }

    @Override
    public String translate(String text, WorkshopTranslateSettings settings) throws Exception {
        WorkshopTranslateLanguageEnum target = settings.getTargetLang();
        if (target == null || target.isAuto() || target.getMicrosoftCode() == null) {
            throw new IllegalArgumentException("Microsoft 翻译目标语言无效");
        }

        StringBuilder endpoint = new StringBuilder(BASE_URL)
                .append("/translate?api-version=3.0&to=")
                .append(URLEncoder.encode(target.getMicrosoftCode(), StandardCharsets.UTF_8));
        WorkshopTranslateLanguageEnum source = settings.getSourceLang();
        if (source != null && !source.isAuto() && source.getMicrosoftCode() != null) {
            endpoint.append("&from=").append(
                    URLEncoder.encode(source.getMicrosoftCode(), StandardCharsets.UTF_8));
        }

        String requestUrl = endpoint.toString();
        URI uri = URI.create(requestUrl);
        String requestPath = uri.getHost() + uri.getRawPath();
        if (uri.getRawQuery() != null && !uri.getRawQuery().isEmpty()) {
            requestPath += "?" + uri.getRawQuery();
        }

        String body = objectMapper.writeValueAsString(List.of(Map.of("Text", text)));
        HttpRequest request = HttpRequest.newBuilder(URI.create(requestUrl))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("User-Agent", USER_AGENT)
                .header("X-MT-Signature", buildSignature(requestPath))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Microsoft 翻译接口返回状态码: " + response.statusCode()
                    + "，" + abbreviate(response.body()));
        }

        JsonNode root = objectMapper.readTree(response.body());
        JsonNode first = root.path(0);
        String detectedLanguage = first.path("detectedLanguage").path("language").asText("");
        // translate 接口会同时返回 detectedLanguage；原文已经是目标语言时直接保留原文，
        // 不再使用机器译文，避免同语言被改写标点或措辞。
        if (isTargetLanguage(detectedLanguage, target)) {
            return text;
        }
        String translated = first.path("translations").path(0).path("text").asText("");
        if (translated.isBlank()) {
            throw new IOException("Microsoft 翻译没有返回结果");
        }
        return translated;
    }

    /**
     * 判断服务商检测到的语言是否就是目标语言。
     *
     * <p>只比较主语言标签：目标 en 可匹配 en-US，目标 zh-Hans 可匹配 zh-Hant；
     * 这样不会把英文/法文等拉丁语系误判成目标语言。
     */
    private boolean isTargetLanguage(String detectedLanguage, WorkshopTranslateLanguageEnum target) {
        String targetCode = target.getMicrosoftCode();
        if (detectedLanguage == null || detectedLanguage.isBlank() || targetCode == null) {
            return false;
        }
        String detectedBase = baseLanguage(detectedLanguage);
        String targetBase = baseLanguage(targetCode);
        return !detectedBase.isBlank() && detectedBase.equals(targetBase);
    }

    /** 取语言标签的主语言，例如 zh-Hans → zh、en-US → en */
    private String baseLanguage(String language) {
        String normalized = language.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        int dash = normalized.indexOf('-');
        return dash > 0 ? normalized.substring(0, dash) : normalized;
    }

    /**
     * 生成与原项目一致的 X-MT-Signature。
     *
     * @param requestPath host + path + query，参与签名
     * @return MSTranslatorAndroidApp::签名::时间::guid
     */
    private String buildSignature(String requestPath) throws Exception {
        String guid = newGuid();
        String escapedUrl = URLEncoder.encode(requestPath, StandardCharsets.UTF_8);
        String dateTime = ZonedDateTime.now(ZoneOffset.UTC).format(SIGNATURE_TIME_FORMAT);
        String signatureText = ("MSTranslatorAndroidApp" + escapedUrl + dateTime + guid)
                .toLowerCase(Locale.ROOT);

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(PRIVATE_KEY, "HmacSHA256"));
        String hash = Base64.getEncoder().encodeToString(mac.doFinal(
                signatureText.getBytes(StandardCharsets.UTF_8)));
        return "MSTranslatorAndroidApp::" + hash + "::" + dateTime + "::" + guid;
    }

    /** 生成 16 字节随机 guid，与原项目 newWorkshopTranslateUCID 等价 */
    private String newGuid() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** 截断上游响应，避免异常信息过长 */
    private String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        String trimmed = body.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) + "…" : trimmed;
    }
}
