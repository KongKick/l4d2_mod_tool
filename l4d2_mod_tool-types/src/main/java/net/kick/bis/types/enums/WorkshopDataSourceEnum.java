package net.kick.bis.types.enums;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 枚举。
 * 职责：定义创意工坊数据源，供配置持久化、接口 DTO 与前端选择器共用。
 * 使用方：domain.workshop 的数据源工厂、trigger 层的工具配置接口。
 */

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 创意工坊数据源。
 *
 * <p>值同时是 app_config 的磁盘契约与前端字符串联合类型，不能随意改名。
 * 新增来源时只需增加枚举值并提供一个 {@code IWorkshopDataSource} 实现，工厂会自动索引。
 */
@Getter
@AllArgsConstructor
public enum WorkshopDataSourceEnum {

    /** 老唐工坊 Bridge，返回 Steam 兼容 JSON，图片仍是 Steam CDN 原始地址 */
    LAOYUTANG("laoyutang", "老唐镜像"),

    /** zhrradiant 的 WordPress REST API，返回其自己的字段结构，图片已由其加速器处理 */
    ZHRRADIANT("zhrradiant", "ZHR 镜像");

    /** 持久化与接口使用的字符串值 */
    private final String value;

    /** 中文说明，用于设置页与日志 */
    private final String desc;

    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按字符串值解析；缺失时回退老唐镜像，非法值抛出参数异常。
     *
     * @param value 配置或请求中的数据源值
     * @return 对应枚举，null/空白返回 LAOYUTANG
     */
    @JsonCreator
    public static WorkshopDataSourceEnum fromValue(String value) {
        if (value == null || value.isBlank()) {
            return LAOYUTANG;
        }
        for (WorkshopDataSourceEnum source : values()) {
            if (source.value.equalsIgnoreCase(value.trim())) {
                return source;
            }
        }
        throw new IllegalArgumentException("未知的工坊数据源：" + value);
    }
}
