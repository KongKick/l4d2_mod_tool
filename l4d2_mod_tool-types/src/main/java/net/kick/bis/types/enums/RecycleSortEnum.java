package net.kick.bis.types.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 回收站条目列表排序字段。
 *
 * <p>value 是接口查询参数与前端契约值；未知值统一回落到创建时间排序。
 */
@Getter
@AllArgsConstructor
public enum RecycleSortEnum {

    /** 原始文件名（Mod 为 VPK 文件名，快照为快照 ID） */
    FILE_NAME("filename", "文件名"),
    /** 展示名称（Mod 名称 / 快照名称） */
    TITLE("title", "名称"),
    /** 条目创建时间 */
    CREATED_AT("createdAt", "创建时间"),
    /** 条目最后更新时间 */
    UPDATED_AT("updatedAt", "更新时间");

    /** 排序字段标识：filename / title / createdAt / updatedAt */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /**
     * 按查询参数查找排序字段。
     *
     * @param value 排序字段字符串，可为 null
     * @return 匹配的枚举；未知或为空时返回创建时间为默认排序
     */
    public static RecycleSortEnum fromValue(String value) {
        for (RecycleSortEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        return CREATED_AT;
    }
}
