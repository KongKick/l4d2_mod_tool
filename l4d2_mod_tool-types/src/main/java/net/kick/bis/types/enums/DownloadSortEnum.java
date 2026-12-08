package net.kick.bis.types.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 下载任务列表排序字段。
 *
 * <p>value 是接口查询参数与前端契约值；未知值统一回落到创建时间排序。
 */
@Getter
@AllArgsConstructor
public enum DownloadSortEnum {

    /** 落盘文件名 */
    FILE_NAME("filename", "文件名"),
    /** 展示标题（Mod 名称） */
    TITLE("title", "Mod 名"),
    /** 任务创建时间 */
    CREATED_AT("createdAt", "创建时间"),
    /** 任务最后更新时间 */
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
    public static DownloadSortEnum fromValue(String value) {
        for (DownloadSortEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        return CREATED_AT;
    }
}
