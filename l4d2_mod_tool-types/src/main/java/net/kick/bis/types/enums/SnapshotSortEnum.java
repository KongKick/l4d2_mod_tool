package net.kick.bis.types.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 快照列表排序字段。
 *
 * <p>value 是接口查询参数与前端契约值；未知值统一回落到创建时间排序。
 */
@Getter
@AllArgsConstructor
public enum SnapshotSortEnum {

    /** 快照名称 */
    NAME("name", "名称"),
    /** 创建时间（manifest 中的 createdAt） */
    CREATED_AT("createdAt", "创建时间"),
    /** 最后更新时间（目录与 manifest 的较新修改时间） */
    UPDATED_AT("updatedAt", "更新时间");

    /** 排序字段标识：name / createdAt / updatedAt */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /**
     * 按查询参数查找排序字段。
     *
     * @param value 排序字段字符串（name / createdAt / updatedAt），可为 null
     * @return 匹配的枚举；未知或为空时返回创建时间为默认排序
     */
    public static SnapshotSortEnum fromValue(String value) {
        for (SnapshotSortEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        return CREATED_AT;
    }
}
