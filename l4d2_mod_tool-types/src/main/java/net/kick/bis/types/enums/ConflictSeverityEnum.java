package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 冲突严重级别。
 *
 * <p>value 是返回给前端的级别字符串，desc 为中文描述，rank 用于排序比较（数值越大越严重）。
 */
@Getter
@AllArgsConstructor
public enum ConflictSeverityEnum {

    /** 严重：地图、missions/scripts 脚本、particles_manifest、soundmixers 等 */
    CRITICAL("critical", "严重", 3),
    /** 警告：vscripts、.phy、.vtx/.vvd、字体、sound.cache、resource 等 */
    WARNING("warning", "警告", 2),
    /** 提示：其余材质、模型、音效等 */
    INFO("info", "提示", 1);

    /** 前端契约值：critical / warning / info */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /** 排序权重：数值越大越严重 */
    private final int rank;

    /** Jackson 序列化输出 value 而非枚举常量名 */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按契约值反查枚举（不区分大小写）。
     *
     * @param value 级别字符串
     * @return 对应枚举
     * @throws IllegalArgumentException 值为空或未知
     */
    public static ConflictSeverityEnum fromValue(String value) {
        for (ConflictSeverityEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的冲突严重级别：" + value);
    }
}
