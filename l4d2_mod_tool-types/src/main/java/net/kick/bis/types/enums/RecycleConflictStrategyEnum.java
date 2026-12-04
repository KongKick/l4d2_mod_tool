package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 回收站恢复时的冲突处理策略。
 *
 * <p>冲突指目标位置已存在同名文件；由前端弹窗一次性选择策略后整批应用。
 */
@Getter
@AllArgsConstructor
public enum RecycleConflictStrategyEnum {

    /** 跳过冲突项，只恢复不冲突的 */
    SKIP("skip", "跳过冲突项"),
    /** 覆盖目标位置的同名文件 */
    OVERWRITE("overwrite", "覆盖同名文件"),
    /** 改名恢复：原名 (1).vpk */
    RENAME("rename", "改名后恢复");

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
     * @param value 策略字符串
     * @return 对应枚举；未知或为空时返回 SKIP
     */
    public static RecycleConflictStrategyEnum fromValue(String value) {
        for (RecycleConflictStrategyEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        return SKIP;
    }
}
