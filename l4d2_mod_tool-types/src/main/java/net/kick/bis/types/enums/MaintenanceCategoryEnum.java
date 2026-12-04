package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 数据清理类别。
 *
 * <p>value 是前端提交清理请求时的类别键；新增清理项时在枚举里加一个值，
 * 设置页会自动多出一行，不需要改前端。
 */
@Getter
@AllArgsConstructor
public enum MaintenanceCategoryEnum {

    /** 数据库里被逻辑删除的历史行：标签、缓存、下载记录、索引等 */
    DB_LOGICAL_DELETED("db_logical_deleted", "数据库冗余记录"),
    /** 下载中途失败留下的 .part 临时文件 */
    DOWNLOAD_TEMP("download_temp", "下载临时文件"),
    /** 快照创建/恢复过程中异常退出留下的临时目录 */
    SNAPSHOT_TEMP("snapshot_temp", "快照临时目录"),
    /** 回收站里的条目：彻底删除后不可恢复 */
    RECYCLE_BIN("recycle_bin", "回收站条目");

    /** 前端契约值 */
    private final String value;

    /** 展示名称 */
    private final String desc;

    /** Jackson 序列化输出 value 而不是枚举常量名 */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * 按契约值反查；未知值返回 null，调用方据此忽略非法请求。
     *
     * @param value 类别键
     * @return 对应枚举；没有匹配时返回 null
     */
    public static MaintenanceCategoryEnum fromValue(String value) {
        if (value == null) {
            return null;
        }
        for (MaintenanceCategoryEnum item : values()) {
            if (item.value.equalsIgnoreCase(value)) {
                return item;
            }
        }
        return null;
    }
}
