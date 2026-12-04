package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 批量启用/禁用动作。
 *
 * <p>value 是接口契约值（enable / disable），desc 为中文描述，仅用于展示或日志。
 */
@Getter
@AllArgsConstructor
public enum BatchActionEnum {

    /** 启用 */
    ENABLE("enable", "启用"),
    /** 禁用 */
    DISABLE("disable", "禁用");

    /** 接口契约值：enable / disable */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /** Jackson 序列化输出 value 而非枚举常量名 */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按契约值反查枚举，供 Jackson 反序列化请求体使用。
     *
     * @param value 动作字符串（enable / disable）
     * @return 对应枚举
     * @throws IllegalArgumentException 值为 null 或未知
     */
    @JsonCreator
    public static BatchActionEnum fromValue(String value) {
        for (BatchActionEnum item : values()) {
            if (item.value.equals(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的批量操作：" + value);
    }
}
