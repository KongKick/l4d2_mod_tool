package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 问题 Mod 查找（二分法）会话状态。
 *
 * <p>该枚举会以字符串形式存入 SQLite 的 problem_scan_session.status，
 * 因此除 @JsonValue 外还需 @JsonCreator 反序列化，兼容历史 JSON 与库中的小写字符串。
 */
@Getter
@AllArgsConstructor
public enum ProblemScanStatusEnum {

    /** 尚未开始 */
    NONE("none", "未开始"),
    /** 查找进行中 */
    ACTIVE("active", "进行中"),
    /** 已定位可疑 Mod */
    FOUND("found", "已定位"),
    /** 已恢复原始启用状态 */
    RESTORED("restored", "已恢复");

    /** 持久化/前端契约值：none / active / found / restored */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /** Jackson 序列化输出 value 而非枚举常量名 */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按契约值反查枚举（不区分大小写），供 Jackson 反序列化已有 JSON 使用。
     *
     * @param value 状态字符串
     * @return 对应枚举
     * @throws IllegalArgumentException 值为空或未知
     */
    @JsonCreator
    public static ProblemScanStatusEnum fromValue(String value) {
        for (ProblemScanStatusEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的问题扫描状态：" + value);
    }
}
