package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 数据目录来源模式。
 *
 * <p>value 是返回给前端的字符串契约，desc 为中文说明；前端据此提示用户数据实际存在哪里。
 */
@Getter
@AllArgsConstructor
public enum DataDirModeEnum {

    /** 安装版默认位置：%LOCALAPPDATA%/l4d2-mod-tool */
    DEFAULT("default", "默认位置"),
    /** 便携模式：程序目录下的 data 文件夹 */
    PORTABLE("portable", "便携模式"),
    /** 用户在设置里指定的目录 */
    CUSTOM("custom", "自定义目录"),
    /** 升级前的旧目录：用户目录下的 .l4d2-mod-tool */
    LEGACY("legacy", "旧版目录");

    /** 前端契约值 */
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
     * @param value 模式字符串
     * @return 对应枚举；未知或为空时返回 DEFAULT
     */
    public static DataDirModeEnum fromValue(String value) {
        for (DataDirModeEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        return DEFAULT;
    }
}
