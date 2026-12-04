package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Mod 导入单项结果状态。
 *
 * <p>value 是返回给前端的状态字符串，desc 为中文描述。
 */
@Getter
@AllArgsConstructor
public enum ModImportStatusEnum {

    /** 已复制进 addons 目录 */
    IMPORTED("imported", "已导入"),
    /** 同名文件已存在，跳过不覆盖 */
    SKIPPED("skipped", "已跳过"),
    /** 导入失败，message 带失败原因 */
    FAILED("failed", "失败");

    /** 前端契约值：imported / skipped / failed */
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
    public static ModImportStatusEnum fromValue(String value) {
        for (ModImportStatusEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的导入状态：" + value);
    }
}
