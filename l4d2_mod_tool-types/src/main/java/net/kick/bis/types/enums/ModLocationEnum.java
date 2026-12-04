package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Mod 在 addons 目录中的位置。
 *
 * <p>value 是返回给前端的位置字符串（与前端 location 字段契约一致），desc 为中文描述。
 */
@Getter
@AllArgsConstructor
public enum ModLocationEnum {

    /** addons 根目录，游戏会加载，视为启用 */
    ROOT("root", "根目录/启用"),
    /** addons/disabled 子目录，游戏不加载，视为禁用 */
    DISABLED("disabled", "disabled 目录/禁用"),
    /** addons/workshop 子目录，创意工坊 Mod */
    WORKSHOP("workshop", "创意工坊");

    /** 前端契约值：root / disabled / workshop */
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
     * @param value 位置字符串
     * @return 对应枚举
     * @throws IllegalArgumentException 值为空或未知
     */
    public static ModLocationEnum fromValue(String value) {
        for (ModLocationEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的 Mod 位置：" + value);
    }
}
