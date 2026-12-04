package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：单个可清理类别的扫描结果。
 * 使用方：trigger 层 MaintenanceController 与 MaintenanceScanResultDTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 可清理类别
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceCategoryDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 类别键：db_logical_deleted / download_temp / snapshot_temp / recycle_bin */
    private String key;

    /** 展示名称 */
    private String label;

    /** 说明：清掉后有什么影响 */
    private String description;

    /** 条目数 */
    private long count;

    /** 占用字节数；数据库记录类为 0 */
    private long bytes;

    /** 是否可清理 */
    private boolean cleanable;

    /** 示例条目名称 */
    @Builder.Default
    private List<String> samples = new ArrayList<>();
}
