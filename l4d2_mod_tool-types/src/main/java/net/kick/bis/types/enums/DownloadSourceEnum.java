package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 下载来源类型。
 *
 * <p>下载管理是公共模块，除创意工坊外后续还会接入直链、其它资源站等来源；
 * value 是前端契约值，desc 仅用于展示与日志。
 */
@Getter
@AllArgsConstructor
public enum DownloadSourceEnum {

    /** 创意工坊：sourceId 为工坊物品 ID */
    WORKSHOP("workshop", "创意工坊"),
    /** 直接给出下载链接 */
    DIRECT("direct", "直链下载"),
    /** 其它来源，后续接入时复用 */
    OTHER("other", "其他来源");

    /** 前端契约值 */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /**
     * Jackson 序列化时输出 value 而不是枚举常量名。
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按 value 反序列化；未知值回退为 OTHER，避免旧数据导致请求解析失败。
     *
     * @param value 前端传入的来源值
     * @return 对应枚举
     */
    @JsonCreator
    public static DownloadSourceEnum fromValue(String value) {
        if (value != null) {
            for (DownloadSourceEnum item : values()) {
                if (item.value.equalsIgnoreCase(value)) {
                    return item;
                }
            }
        }
        return OTHER;
    }
}
