package net.kick.bis.types.enums;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 枚举。
 * 职责：定义工坊翻译的源语言/目标语言，并集中维护各服务商的语言代码映射。
 * 使用方：domain.workshop 的翻译服务、Microsoft/Yandex Provider、trigger 层的配置接口。
 */

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 工坊翻译语言。
 *
 * <p>value 是本地配置与前端使用的稳定值；Microsoft/Yandex 的接口代码可能不同，
 * 统一通过 {@link #getMicrosoftCode()} / {@link #getYandexCode()} 映射，避免在 Provider 里散落 if。
 */
@Getter
@AllArgsConstructor
public enum WorkshopTranslateLanguageEnum {

    /** 仅用于源语言：交给翻译服务自动识别 */
    AUTO("auto", "自动检测", null, null, "自动识别"),

    /** 简体中文；默认目标语言 */
    ZH_HANS("zh-Hans", "简体中文", "zh-Hans", "zh", "简体中文"),

    /** 英语 */
    EN("en", "英语", "en", "en", "英语"),

    /** 日语 */
    JA("ja", "日语", "ja", "ja", "日语"),

    /** 韩语 */
    KO("ko", "韩语", "ko", "ko", "韩语"),

    /** 俄语 */
    RU("ru", "俄语", "ru", "ru", "俄语"),

    /** 法语 */
    FR("fr", "法语", "fr", "fr", "法语"),

    /** 德语 */
    DE("de", "德语", "de", "de", "德语"),

    /** 西班牙语 */
    ES("es", "西班牙语", "es", "es", "西班牙语");

    /** 持久化与接口使用的字符串值 */
    private final String value;

    /** 中文说明，用于设置页与日志 */
    private final String desc;

    /** Microsoft Translator 的语言代码；AUTO 为 null */
    private final String microsoftCode;

    /** Yandex 翻译的语言代码；AUTO 为 null */
    private final String yandexCode;

    /** 给自定义 AI 提示词使用的语言名称 */
    private final String promptName;

    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按字符串值解析；缺失时回退自动检测，非法值抛出参数异常。
     *
     * @param value 配置或请求中的语言值
     * @return 对应枚举，null/空白返回 AUTO
     */
    @JsonCreator
    public static WorkshopTranslateLanguageEnum fromValue(String value) {
        if (value == null || value.isBlank()) {
            return AUTO;
        }
        for (WorkshopTranslateLanguageEnum language : values()) {
            if (language.value.equalsIgnoreCase(value.trim())) {
                return language;
            }
        }
        throw new IllegalArgumentException("不支持的翻译语言：" + value);
    }

    /**
     * 读取配置时使用：非法值回退指定语言，避免一条脏配置导致工坊详情无法翻译。
     *
     * @param value    配置中的语言值
     * @param fallback 解析失败时的回退值
     * @return 解析结果或回退值
     */
    public static WorkshopTranslateLanguageEnum fromConfig(String value, WorkshopTranslateLanguageEnum fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return fromValue(value);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    /** 是否为“自动检测” */
    public boolean isAuto() {
        return this == AUTO;
    }
}
