package net.kick.bis.domain.maintenance.model.valobj;

/*
 * 文件职责：单类可清理数据的扫描结果（值对象）。
 * 所属领域：maintenance（数据清理，只处理「确定无用的残留」）。
 * 关键依赖：无。
 * 数据来源/去向：由 MaintenanceService 扫描数据库与数据目录后组装，交给 trigger 层 Converter。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 一类可清理数据的扫描结果。
 *
 * <p>一个类别对应一种清理动作，用户可按类别单独清理，也可一次性全清。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceCategory {

    /** 类别键：前端按此提交清理请求，新增类别只加常量 */
    private String key;

    /** 展示名称 */
    private String label;

    /** 说明：这类数据是什么、清掉后有什么影响 */
    private String description;

    /** 条目数（记录行数或目录 / 文件个数） */
    private long count;

    /** 占用字节数；数据库记录这类不占磁盘的类别为 0 */
    private long bytes;

    /** 是否可清理：false 时只展示不提供清理（例如扫描到但需人工确认的异常） */
    private boolean cleanable;

    /** 示例条目名称，最多几条，便于用户判断是不是认识的东西 */
    private List<String> samples;
}
