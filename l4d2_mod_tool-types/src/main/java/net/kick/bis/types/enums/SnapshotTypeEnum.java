package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 快照类型枚举，区分“仅文件名”与“完整文件”两类快照。
 *
 * <p>value 是 manifest.json 中记录的 type 字符串，也是返回给前端的取值，
 * desc 是中文描述，仅用于展示或日志。
 */
@Getter
@AllArgsConstructor
public enum SnapshotTypeEnum {

    /** 仅文件名快照：只记录 addons 根目录的 VPK 文件名，恢复时在根目录/disabled 之间搬移 */
    FILENAME("filename", "仅文件名快照"),
    /** 完整文件快照：打包 VPK、伴随文件与 addonlist.txt，可还原文件内容 */
    FULL("full", "完整文件快照");

    /** 快照类型标识：filename / full，与 manifest.json 的 type 字段一致 */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /**
     * Jackson 序列化时输出 value 而不是枚举常量名（FILENAME / FULL）。
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按 type 字符串查找枚举。
     *
     * @param value 快照类型字符串（filename / full），可为 null
     * @return 匹配的枚举
     * @throws IllegalArgumentException 值为 null 或未知
     */
    public static SnapshotTypeEnum fromValue(String value) {
        for (SnapshotTypeEnum item : values()) {
            if (item.value.equals(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知快照类型: " + value);
    }
}
