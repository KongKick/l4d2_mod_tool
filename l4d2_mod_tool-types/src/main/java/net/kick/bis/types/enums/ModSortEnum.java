package net.kick.bis.types.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Mod 列表排序字段。
 *
 * <p>value 是接口查询参数与前端契约值；未知值统一回落到文件名排序，
 * 避免非法参数导致列表接口失败。
 */
@Getter
@AllArgsConstructor
public enum ModSortEnum {

    /** 文件名（不区分大小写） */
    FILE_NAME("filename", "文件名"),
    /** Mod 名称（addoninfo 标题，缺失时退回文件名） */
    TITLE("title", "Mod 名"),
    /** 文件最后修改时间 */
    UPDATED("updated", "更新时间"),
    /** addonlist.txt 中的加载顺序 */
    LOAD_ORDER("loadOrder", "加载顺序");

    /** 排序字段标识：filename / title / updated / loadOrder */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /**
     * 按查询参数查找排序字段。
     *
     * @param value 排序字段字符串（filename / title / updated / loadOrder），可为 null
     * @return 匹配的枚举；未知或为空时返回文件名为默认排序
     */
    public static ModSortEnum fromValue(String value) {
        for (ModSortEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        return FILE_NAME;
    }
}
