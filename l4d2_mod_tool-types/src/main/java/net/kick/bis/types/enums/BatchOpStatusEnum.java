package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 批量启用/禁用单项结果状态。
 *
 * <p>value 是返回给前端的状态字符串，desc 为中文描述。
 */
@Getter
@AllArgsConstructor
public enum BatchOpStatusEnum {

    /** 该项操作成功 */
    SUCCESS("success", "成功"),
    /** 该项操作失败，message 带失败原因 */
    FAILED("failed", "失败");

    /** 前端契约值：success / failed */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /** Jackson 序列化输出 value 而非枚举常量名 */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按契约值反查枚举（不区分大小写）。
     *
     * @param value 状态字符串
     * @return 对应枚举
     * @throws IllegalArgumentException 值为空或未知
     */
    public static BatchOpStatusEnum fromValue(String value) {
        for (BatchOpStatusEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的批量操作状态：" + value);
    }
}
