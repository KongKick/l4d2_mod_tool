package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊翻译门面，读取配置、选择服务商、处理缓存、长文本分段与“失败回退原文”。
 * 所属层：领域服务层（domain.workshop.service）。
 * 关键依赖：IConfigStore、WorkshopTranslateProviderFactory、WorkshopTranslationResult。
 * 数据流：trigger 层 → 本类 → Provider（Microsoft / Yandex / 自定义 AI）→ 第三方接口；
 *         超过 Provider 单次上限的长描述会按自然边界切段逐段翻译再拼接，
 *         结果写入进程内短缓存，详情页重复打开同一 Mod 不再重复请求。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.workshop.adapter.port.IWorkshopTranslateProvider;
import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslateSettings;
import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslationResult;
import net.kick.bis.domain.workshop.service.translate.WorkshopTranslateProviderFactory;
import net.kick.bis.types.enums.WorkshopTranslateLanguageEnum;
import net.kick.bis.types.enums.WorkshopTranslateProviderEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工坊翻译服务。
 *
 * <p>生命周期：Spring 单例（@Service）。
 * 线程安全：配置每次从 SQLite 读取；翻译缓存为 ConcurrentHashMap，允许并发读写的最终一致；
 * 相同文本并发未命中时可能重复请求一次上游，不影响结果。
 *
 * <p>持有的可变状态：翻译结果短缓存（进程内，重启清空）。
 */
@Slf4j
@Service
public class WorkshopTranslationService implements IWorkshopTranslationService {

    /** 缓存条目上限，防止长时间运行后无限增长 */
    private static final int MAX_CACHE_ENTRIES = 400;

    /** 缓存有效期：6 小时；工坊标题/描述更新频率低，过期后重新翻译 */
    private static final long CACHE_TTL_MILLIS = 6L * 60 * 60 * 1000;

    /** 单个分片失败后的重试次数：429 限流与瞬时网络抖动重试后通常可恢复 */
    private static final int MAX_SEGMENT_RETRIES = 2;

    /** 重试退避基数，按 600ms、1200ms 递增，避免瞬间打满上游限流 */
    private static final long RETRY_BACKOFF_MILLIS = 600L;

    /** 长文本分片时优先选择的句末标记，按长度从长到短尝试 */
    private static final List<String> SENTENCE_MARKERS =
            List.of(". ", "! ", "? ", "。", "！", "？", "；");

    @Autowired
    private IConfigStore configStore;

    @Autowired
    private WorkshopTranslateProviderFactory providerFactory;

    private final Map<String, CachedTranslation> cache = new ConcurrentHashMap<>();

    @Override
    public WorkshopTranslationResult translate(String text) {
        String original = StringUtils.trimToEmpty(text);
        if (original.isBlank()) {
            return WorkshopTranslationResult.builder()
                    .text(original)
                    .translated(false)
                    .error("待翻译文本为空")
                    .build();
        }

        WorkshopTranslateSettings settings = loadSettings();
        WorkshopTranslationResult.WorkshopTranslationResultBuilder base = WorkshopTranslationResult.builder()
                .text(original)
                .translated(false)
                .provider(settings.getProvider() == null ? null : settings.getProvider().getValue())
                .sourceLang(settings.getSourceLang() == null ? null : settings.getSourceLang().getValue())
                .targetLang(settings.getTargetLang() == null ? null : settings.getTargetLang().getValue());

        if (!settings.isEnabled()) {
            return base.error("工坊翻译未开启").build();
        }
        WorkshopTranslateLanguageEnum target = settings.getTargetLang();
        WorkshopTranslateLanguageEnum source = settings.getSourceLang();
        if (target == null || target.isAuto()) {
            return base.error("翻译目标语言未设置").build();
        }
        // 源语言与目标语言相同：不需要调用翻译服务
        if (source != null && !source.isAuto() && source == target) {
            return base.build();
        }
        // 能从字符集明确判断原文已经是目标语言时，直接保留原文，避免无意义的翻译请求。
        // 拉丁/西里尔语系无法靠字符集区分，交给服务商的语言检测处理。
        if (isObviousTargetLanguage(original, target)) {
            return base.build();
        }

        String cacheKey = cacheKey(settings, original);
        CachedTranslation cached = cache.get(cacheKey);
        if (cached != null && cached.expiresAt() > System.currentTimeMillis()) {
            return base.text(cached.text())
                    .translated(!sameText(cached.text(), original))
                    .build();
        }

        try {
            IWorkshopTranslateProvider provider = providerFactory.get(settings.getProvider());
            String translated = translateLongText(provider, settings, original);
            if (translated.isBlank()) {
                return base.error("翻译服务没有返回结果").build();
            }
            if (sameText(translated, original)) {
                // 服务商判断源文本已经是目标语言：保留原文，缓存这个“无需翻译”的结果，
                // 避免同一 Mod 每次打开都重复请求语言检测。
                cache.put(cacheKey, new CachedTranslation(original, System.currentTimeMillis() + CACHE_TTL_MILLIS));
                trimCacheIfNeeded();
                return base.build();
            }
            cache.put(cacheKey, new CachedTranslation(translated, System.currentTimeMillis() + CACHE_TTL_MILLIS));
            trimCacheIfNeeded();
            return base.text(translated).translated(true).build();
        } catch (Exception e) {
            // 用户要求翻译失败时回退原文：这里只记录原因，不中断详情展示
            String message = describeException(e);
            log.warn("工坊翻译失败: provider={}, source={}, target={}, reason={}",
                    settings.getProvider(), settings.getSourceLang(), settings.getTargetLang(), message);
            return base.error(abbreviate(message)).build();
        }
    }

    /**
     * 翻译长文本：超过服务商单次上限时切成多段，逐段翻译后按原顺序拼接。
     *
     * <p>切段的目的是把单次请求压在稳定的体积区间：这个 Mod（描述 2904 字符）
     * 第一次打开时整段请求被 429 拒绝，切段后同一天再请求即可成功。
     * 429 的具体阈值由服务端限流状态决定，切段 + 重试是降低失败概率，不是消除限流。
     *
     * @param provider 已选中的翻译服务商
     * @param settings 当前翻译设置
     * @param text     完整原文
     * @return 完整译文；任一分片最终失败时抛出该分片的异常
     * @throws Exception 任一分片在上游持续失败
     * 副作用：可能向第三方翻译服务发起多次 HTTP 请求
     */
    private String translateLongText(IWorkshopTranslateProvider provider, WorkshopTranslateSettings settings,
                                     String text) throws Exception {
        int limit = Math.max(1, provider.maxTextLength());
        if (text.length() <= limit) {
            return translateSegment(provider, settings, text);
        }
        List<String> segments = splitText(text, limit);
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < segments.size(); i++) {
            // 分片之间保持顺序；失败时抛出，由上层统一记录原因并回退原文
            result.append(translateSegment(provider, settings, segments.get(i)));
        }
        return result.toString();
    }

    /**
     * 翻译单个分片，带有限次重试。
     *
     * @param provider 翻译服务商
     * @param settings 当前翻译设置
     * @param segment  分片原文（已保证不超过服务商上限）
     * @return 分片译文，保留原文末尾的换行，避免拼接后段落粘连
     * @throws Exception 重试次数用尽或错误不可重试
     * 副作用：向第三方翻译服务发起 1~3 次 HTTP 请求
     */
    private String translateSegment(IWorkshopTranslateProvider provider, WorkshopTranslateSettings settings,
                                    String segment) throws Exception {
        Exception lastError = null;
        for (int attempt = 0; attempt <= MAX_SEGMENT_RETRIES; attempt++) {
            try {
                String translated = StringUtils.trimToEmpty(provider.translate(segment, settings));
                if (translated.isBlank()) {
                    throw new java.io.IOException("翻译服务没有返回结果");
                }
                return keepTrailingBreaks(segment, translated);
            } catch (Exception e) {
                lastError = e;
                if (attempt == MAX_SEGMENT_RETRIES || !isRetryable(e)) {
                    throw e;
                }
                // 429/超时属于可恢复错误：退避后再试，避免整段描述直接放弃翻译
                sleepQuietly(RETRY_BACKOFF_MILLIS * (attempt + 1));
            }
        }
        throw lastError;
    }

    /**
     * 判断异常是否值得重试。
     *
     * <p>只看可识别的限流与超时：参数错误、语言不支持等重试也不会有结果。
     */
    private boolean isRetryable(Exception e) {
        if (e instanceof java.net.http.HttpTimeoutException) {
            return true;
        }
        String message = StringUtils.defaultString(e.getMessage());
        return message.contains("429") || message.contains("502") || message.contains("503");
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 把长文本按自然边界切成不超过 limit 的片段。
     *
     * <p>优先段落（空行）> 换行 > 句子结尾 > 空格 > 硬切，尽量不把一句英文从中间截断，
     * 译文读起来才连贯；硬切时避免切在代理对中间产生半个字符。
     */
    private List<String> splitText(String text, int limit) {
        List<String> segments = new ArrayList<>();
        int start = 0;
        int length = text.length();
        while (start < length) {
            if (length - start <= limit) {
                segments.add(text.substring(start));
                break;
            }
            int cut = findCutPosition(text, start, start + limit);
            segments.add(text.substring(start, cut));
            start = cut;
        }
        return segments;
    }

    /** 在 (start, hardEnd] 内找最靠后的自然边界，返回切分位置；找不到时硬切 */
    private int findCutPosition(String text, int start, int hardEnd) {
        int paragraph = text.lastIndexOf("\n\n", hardEnd - 1);
        if (paragraph >= start && paragraph + 2 <= hardEnd) {
            return paragraph + 2;
        }
        int line = text.lastIndexOf('\n', hardEnd - 1);
        if (line >= start) {
            return line + 1;
        }
        int sentence = lastSentenceEnd(text, start, hardEnd);
        if (sentence > start) {
            return sentence;
        }
        int space = text.lastIndexOf(' ', hardEnd - 1);
        if (space >= start) {
            return space + 1;
        }
        int cut = hardEnd;
        // 不在代理对中间切开，否则译文里会出现半个 emoji
        if (cut > start && Character.isLowSurrogate(text.charAt(cut))) {
            cut--;
        }
        return cut;
    }

    /** 找 (start, hardEnd] 内最靠后的句末位置，返回标点之后的下标；找不到返回 -1 */
    private int lastSentenceEnd(String text, int start, int hardEnd) {
        int best = -1;
        for (String marker : SENTENCE_MARKERS) {
            int fromIndex = hardEnd - marker.length();
            if (fromIndex < start) {
                continue;
            }
            int index = text.lastIndexOf(marker, fromIndex);
            if (index >= start) {
                best = Math.max(best, index + marker.length());
            }
        }
        return best;
    }

    /**
     * 保留分片原文末尾的空白。
     *
     * <p>翻译服务通常会 trim 掉结尾换行，直接拼接会让段落黏在一起；
     * 这里在译文缺少结尾空白时补回原文的换行。
     */
    private String keepTrailingBreaks(String source, String translated) {
        String trailing = trailingWhitespace(source);
        if (trailing.isEmpty()) {
            return translated;
        }
        String translatedTrailing = trailingWhitespace(translated);
        if (!translatedTrailing.isEmpty()) {
            return translated;
        }
        return translated + trailing;
    }

    private String trailingWhitespace(String text) {
        int end = text.length();
        int begin = end;
        while (begin > 0 && Character.isWhitespace(text.charAt(begin - 1))) {
            begin--;
        }
        return text.substring(begin, end);
    }

    /**
     * 从 app_config 读取当前翻译设置。
     *
     * <p>非法值按默认值回退：服务商微软、源语言自动检测、目标语言简体中文。
     */
    private WorkshopTranslateSettings loadSettings() {
        Config config = configStore.get();
        WorkshopTranslateProviderEnum provider = WorkshopTranslateProviderEnum.fromConfig(
                config.getWorkshopTranslateProvider(), WorkshopTranslateProviderEnum.MICROSOFT);
        WorkshopTranslateLanguageEnum source = WorkshopTranslateLanguageEnum.fromConfig(
                config.getWorkshopTranslateSourceLang(), WorkshopTranslateLanguageEnum.AUTO);
        WorkshopTranslateLanguageEnum target = WorkshopTranslateLanguageEnum.fromConfig(
                config.getWorkshopTranslateTargetLang(), WorkshopTranslateLanguageEnum.ZH_HANS);
        if (target.isAuto()) {
            target = WorkshopTranslateLanguageEnum.ZH_HANS;
        }
        return WorkshopTranslateSettings.builder()
                .enabled(Boolean.TRUE.equals(config.getWorkshopTranslateEnabled()))
                .provider(provider)
                .sourceLang(source)
                .targetLang(target)
                .customBaseUrl(config.getWorkshopTranslateCustomBaseUrl())
                .customApiKey(config.getWorkshopTranslateCustomApiKey())
                .customModelId(config.getWorkshopTranslateCustomModelId())
                .build();
    }

    /** 缓存键包含服务商与源/目标语言；自定义 AI 还包含 Base URL 与模型，换接口后不会命中旧译文 */
    private String cacheKey(WorkshopTranslateSettings settings, String text) {
        StringBuilder key = new StringBuilder()
                .append(settings.getProvider().getValue()).append("|")
                .append(settings.getSourceLang().getValue()).append("|")
                .append(settings.getTargetLang().getValue()).append("|");
        if (settings.getProvider() == WorkshopTranslateProviderEnum.CUSTOM) {
            key.append(StringUtils.defaultString(settings.getCustomBaseUrl())).append("|")
                    .append(StringUtils.defaultString(settings.getCustomModelId())).append("|");
        }
        return key.append(hashText(text)).toString();
    }

    /** 文本很长时用 SHA-256 作为缓存键，避免把整段描述复制进 Map */
    private String hashText(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            // SHA-256 在所有 JDK 都必须存在；兜底只用 hashCode，保证功能不中断
            return Integer.toHexString(text.hashCode());
        }
    }

    /** 过期条目优先清理；仍超上限时整体清空，保证缓存不会无限增长 */
    private void trimCacheIfNeeded() {
        if (cache.size() <= MAX_CACHE_ENTRIES) {
            return;
        }
        long now = System.currentTimeMillis();
        cache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
        if (cache.size() > MAX_CACHE_ENTRIES) {
            cache.clear();
        }
    }

    /**
     * 判断原文是否已经明显是目标语言。
     *
     * <p>只处理能靠字符集区分的语言：中文、日文、韩文；英语/法语/德语/西班牙语/俄语
     * 都用拉丁或西里尔字母，存在多语言共用字母的情况，交由 Microsoft/Yandex 的语言检测结果判断。
     * 日文汉字与中文都落在 CJK 区，所以中文判断额外要求没有假名/谚文，避免把日文误判成中文。
     */
    private boolean isObviousTargetLanguage(String text, WorkshopTranslateLanguageEnum target) {
        int cjk = 0;
        int kana = 0;
        int hangul = 0;
        int latin = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            i += Character.charCount(codePoint);
            if (isCjk(codePoint)) {
                cjk++;
            } else if (isKana(codePoint)) {
                kana++;
            } else if (isHangul(codePoint)) {
                hangul++;
            } else if ((codePoint >= 'a' && codePoint <= 'z')
                    || (codePoint >= 'A' && codePoint <= 'Z')) {
                latin++;
            }
        }
        return switch (target) {
            case ZH_HANS -> cjk > 0 && kana == 0 && hangul == 0 && cjk >= latin;
            case JA -> kana > 0 && kana >= latin;
            case KO -> hangul > 0 && hangul >= latin;
            default -> false;
        };
    }

    private boolean isCjk(int codePoint) {
        return (codePoint >= 0x4E00 && codePoint <= 0x9FFF)
                || (codePoint >= 0x3400 && codePoint <= 0x4DBF)
                || (codePoint >= 0xF900 && codePoint <= 0xFAFF);
    }

    private boolean isKana(int codePoint) {
        return (codePoint >= 0x3040 && codePoint <= 0x30FF)
                || (codePoint >= 0x31F0 && codePoint <= 0x31FF)
                || (codePoint >= 0xFF66 && codePoint <= 0xFF9D);
    }

    private boolean isHangul(int codePoint) {
        return (codePoint >= 0x1100 && codePoint <= 0x11FF)
                || (codePoint >= 0x3130 && codePoint <= 0x318F)
                || (codePoint >= 0xAC00 && codePoint <= 0xD7AF);
    }

    /** 去掉空白后比较，避免仅空格差异被当成有效翻译 */
    private boolean sameText(String left, String right) {
        return normalizeComparable(left).equals(normalizeComparable(right));
    }

    private String normalizeComparable(String text) {
        return text == null ? "" : text.replaceAll("\\s+", "").trim();
    }

    /** 把底层网络异常转成用户可读的短原因；具体堆栈只由日志记录 */
    private String describeException(Exception e) {
        String message = StringUtils.defaultString(e.getMessage());
        if (message.contains("429")) {
            return "翻译服务限流（429），请稍后重试";
        }
        if (e instanceof java.net.ConnectException
                || e instanceof java.net.http.HttpConnectTimeoutException) {
            return "无法连接翻译服务";
        }
        if (e instanceof java.net.http.HttpTimeoutException) {
            return "翻译服务响应超时";
        }
        return StringUtils.defaultIfBlank(e.getMessage(), e.getClass().getSimpleName());
    }

    private String abbreviate(String message) {
        String trimmed = StringUtils.trimToEmpty(message);
        return trimmed.length() > 240 ? trimmed.substring(0, 240) + "…" : trimmed;
    }

    /** 进程内翻译缓存条目 */
    private record CachedTranslation(String text, long expiresAt) {
    }
}
