package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊翻译门面，读取配置、选择服务商、处理缓存与“失败回退原文”。
 * 所属层：领域服务层（domain.workshop.service）。
 * 关键依赖：IConfigStore、WorkshopTranslateProviderFactory、WorkshopTranslationResult。
 * 数据流：trigger 层 → 本类 → Provider（Microsoft / Yandex / 自定义 AI）→ 第三方接口；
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
import java.util.HexFormat;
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
            String translated = StringUtils.trimToEmpty(provider.translate(original, settings));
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
