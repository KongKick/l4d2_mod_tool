package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 问题 Mod 查找（二分法）的提交反馈结果。
 *
 * <p>value 是接口契约值（still_exists / gone），desc 为中文描述，仅用于展示或日志。
 */
@Getter
@AllArgsConstructor
public enum ProblemScanSubmitResultEnum {

    /** 仍有问题 */
    STILL_EXISTS("still_exists", "仍有问题"),
    /** 已恢复正常 */
    GONE("gone", "已恢复");

    /** 接口契约值：still_exists / gone */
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
     * @param value 结果字符串（still_exists / gone）
     * @return 对应枚举
     * @throws IllegalArgumentException 值为 null 或未知
     */
    @JsonCreator
    public static ProblemScanSubmitResultEnum fromValue(String value) {
        for (ProblemScanSubmitResultEnum item : values()) {
            if (item.value.equals(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的查找结果：" + value);
    }
}
