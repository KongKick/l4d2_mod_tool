package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 回收站条目类型。
 *
 * <p>value 是返回给前端的字符串契约；新增可删除数据类型时只加枚举值，
 * 恢复逻辑按类型分发，不需要改表结构。
 */
@Getter
@AllArgsConstructor
public enum RecycleKindEnum {

    /** addons 下的 Mod 文件（含同名伴随文件） */
    MOD("mod", "Mod 文件"),
    /** 数据目录下的快照目录 */
    SNAPSHOT("snapshot", "快照"),
    /** 预留：导入覆盖前的备份 */
    BACKUP("backup", "备份");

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
     * @param value 类型字符串
     * @return 对应枚举；未知或为空时返回 null
     */
    public static RecycleKindEnum fromValue(String value) {
        for (RecycleKindEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        return null;
    }
}
