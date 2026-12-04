package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 快照恢复计划中单个动作的类型枚举。
 *
 * <p>value 是返回给前端的动作标识（与前端 kind 字段一致），desc 是中文描述，
 * 仅用于展示或日志。
 */
@Getter
@AllArgsConstructor
public enum SnapshotRestoreActionKindEnum {

    /** 启用：文件从 disabled 移回根目录 */
    ENABLE("enable", "启用文件（从 disabled 移回根目录）"),
    /** 禁用：根目录中不在快照里的文件移入 disabled */
    DISABLE("disable", "禁用文件（从根目录移入 disabled）"),
    /** 还原：用快照中的文件内容覆盖当前文件 */
    RESTORE("restore", "从快照还原文件内容"),
    /** 跳过：文件已在目标位置或内容与快照一致，无需处理 */
    SKIP("skip", "无需处理"),
    /** 缺失：快照中存在但当前目录缺失，无法恢复 */
    MISSING("missing", "快照文件缺失，无法恢复");

    /** 前端契约值：enable / disable / restore / skip / missing */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /**
     * Jackson 序列化时输出 value 而不是枚举常量名（ENABLE 等）。
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按动作标识查找枚举。
     *
     * @param value 动作标识（enable / disable / restore / skip / missing），可为 null
     * @return 匹配的枚举
     * @throws IllegalArgumentException 值为 null 或未知
     */
    public static SnapshotRestoreActionKindEnum fromValue(String value) {
        for (SnapshotRestoreActionKindEnum item : values()) {
            if (item.value.equals(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知快照动作类型: " + value);
    }
}
