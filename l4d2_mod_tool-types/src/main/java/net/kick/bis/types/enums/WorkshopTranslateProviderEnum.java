package net.kick.bis.types.enums;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 枚举。
 * 职责：定义工坊标题/描述翻译使用的服务商，供配置持久化、翻译策略工厂与设置页共用。
 * 使用方：domain.workshop 的翻译服务与 Provider 工厂、trigger 层的工具配置接口。
 */

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 工坊翻译服务商。
 *
 * <p>值同时是 app_config 的磁盘契约与前端字符串联合类型，不能随意改名。
 * 新增服务商时增加枚举值并实现一个 {@code IWorkshopTranslateProvider}，工厂会自动索引。
 */
@Getter
@AllArgsConstructor
public enum WorkshopTranslateProviderEnum {

    /** 微软翻译匿名接口（与原项目的默认实现一致） */
    MICROSOFT("microsoft", "微软翻译"),

    /** Yandex 翻译公开接口，支持先检测源语言 */
    YANDEX("yandex", "Yandex 翻译"),

    /** 任意 OpenAI 兼容接口，由用户填写 Base URL、API Key 与模型 ID */
    CUSTOM("custom", "自定义 AI");

    /** 持久化与接口使用的字符串值 */
    private final String value;

    /** 中文说明，用于设置页与日志 */
    private final String desc;

    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按字符串值解析；缺失时回退微软翻译，非法值抛出参数异常。
     *
     * @param value 配置或请求中的服务商值
     * @return 对应枚举，null/空白返回 MICROSOFT
     */
    @JsonCreator
    public static WorkshopTranslateProviderEnum fromValue(String value) {
        if (value == null || value.isBlank()) {
            return MICROSOFT;
        }
        for (WorkshopTranslateProviderEnum provider : values()) {
            if (provider.value.equalsIgnoreCase(value.trim())) {
                return provider;
            }
        }
        throw new IllegalArgumentException("不支持的翻译服务：" + value);
    }

    /**
     * 读取配置时使用：非法值回退默认服务商，避免一条脏配置让工坊详情不可用。
     *
     * @param value    配置中的服务商值
     * @param fallback 解析失败时的回退值
     * @return 解析结果或回退值
     */
    public static WorkshopTranslateProviderEnum fromConfig(String value, WorkshopTranslateProviderEnum fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return fromValue(value);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
