package net.kick.bis.types.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 问题 Mod 排查会话中 Mod 条目所属的集合类型。
 *
 * <p>用于把原来揉在一个 JSON 里的 5 个列表 + 可疑项拆成同一张明细表的不同行。
 */
@Getter
@AllArgsConstructor
public enum ProblemScanItemListEnum {

    /** 会话开始时的全部启用文件快照 */
    ORIGINAL_ENABLED("original_enabled", "原始启用集合"),
    /** 本轮待二分的候选集合 */
    CURRENT_CANDIDATES("current_candidates", "本轮候选"),
    /** 本轮被禁用的文件 */
    CURRENT_DISABLED("current_disabled", "本轮禁用"),
    /** 本轮保持启用的文件 */
    CURRENT_ENABLED("current_enabled", "本轮启用"),
    /** 相对原始集合当前实际处于禁用状态的文件 */
    APPLIED_DISABLED("applied_disabled", "已禁用集合"),
    /** 定位到的可疑 Mod，单条 */
    SUSPICIOUS("suspicious", "可疑 Mod");

    /** 持久化值（数据库列存储该值） */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /**
     * 按持久化值反查枚举。
     *
     * @param value 持久化值
     * @return 对应枚举
     * @throws IllegalArgumentException 值为空或未知
     */
    public static ProblemScanItemListEnum fromValue(String value) {
        for (ProblemScanItemListEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        throw new IllegalArgumentException("未知的排查条目集合类型：" + value);
    }
}
