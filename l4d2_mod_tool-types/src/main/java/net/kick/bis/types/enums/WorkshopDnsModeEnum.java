package net.kick.bis.types.enums;

/*
 * 文件职责：工坊 DNS 解析模式枚举，供配置持久化、接口校验与工坊 HTTP 客户端共用。
 * 所属层：共享内核（types.enums）。
 * 关键依赖：Jackson 的 @JsonValue / @JsonCreator，保证磁盘与接口都使用小写字符串。
 * 数据流：app_config(workshop_dns_mode) → Config → WorkshopDnsSettings → 工坊 HTTP 客户端。
 */

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 工坊 DNS 模式。
 *
 * <p>各模式只决定工坊 API 域名的解析服务器，不修改 Windows 系统 DNS；
 * 图片和 Mod 文件下载仍由网络加速模块处理。
 */
@Getter
@AllArgsConstructor
public enum WorkshopDnsModeEnum {

    /** 跟随 Windows 当前 DNS，等价于加入该功能前的行为 */
    SYSTEM("system", "使用系统 DNS"),

    /** 腾讯公共 DNS */
    DNSPOD("dnspod", "腾讯 DNS"),

    /** 阿里公共 DNS */
    ALIDNS("alidns", "阿里 DNS"),

    /** 用户填写的单个 IPv4 / IPv6 DNS 服务器 */
    CUSTOM("custom", "自定义 DNS");

    private final String value;
    private final String desc;

    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按小写字符串解析模式，非法值抛 IllegalArgumentException。
     *
     * @param value 配置或请求中的模式值
     * @return 对应枚举，永不为 null
     * @throws IllegalArgumentException 值为空或未知
     */
    @JsonCreator
    public static WorkshopDnsModeEnum fromValue(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("工坊 DNS 模式不能为空");
        }
        String normalized = value.trim().toLowerCase();
        for (WorkshopDnsModeEnum item : values()) {
            if (item.value.equals(normalized)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的工坊 DNS 模式: " + value);
    }

    /**
     * 固定公共 DNS 的服务器地址；系统与自定义模式返回空串，由调用方补充。
     */
    public String fixedServer() {
        return switch (this) {
            case SYSTEM -> "";
            case DNSPOD -> "119.29.29.29";
            case ALIDNS -> "223.5.5.5";
            case CUSTOM -> "";
        };
    }
}
