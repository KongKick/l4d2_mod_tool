package net.kick.bis.types.enums;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 枚举。
 * 职责：定义 Steam CDN 优选 IP 的加速模式，供配置持久化、接口 DTO 与前端契约共用。
 * 使用方：domain.network 的 NetworkAccelerationService、trigger 层的网络加速接口。
 */

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Steam CDN 优选 IP 加速模式。
 *
 * <p>值同时是 app_config 的磁盘契约与前端字符串联合类型，不能随意改名。
 */
@Getter
@AllArgsConstructor
public enum NetworkAccelerationModeEnum {

    /** 自动测速，选延迟与下载速度综合最优的候选 IP */
    AUTO("auto", "自动优选最佳 IP"),

    /** 固定使用用户指定或从候选列表选中的 IP，不测速 */
    MANUAL("manual", "手动指定 IP");

    /** 持久化与接口使用的字符串值 */
    private final String value;

    /** 中文说明，仅用于日志与提示 */
    private final String desc;

    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按字符串值解析；缺失时回退自动模式，非法值抛出参数异常。
     *
     * @param value 配置或请求中的模式值
     * @return 对应枚举，null/空白返回 AUTO
     */
    @JsonCreator
    public static NetworkAccelerationModeEnum fromValue(String value) {
        if (value == null || value.isBlank()) {
            return AUTO;
        }
        for (NetworkAccelerationModeEnum mode : values()) {
            if (mode.value.equalsIgnoreCase(value.trim())) {
                return mode;
            }
        }
        throw new IllegalArgumentException("未知的加速模式：" + value);
    }
}
