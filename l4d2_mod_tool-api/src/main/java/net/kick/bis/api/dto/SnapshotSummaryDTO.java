package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：快照列表项，作为 GET /api/v1/snapshots 的列表元素，也是创建快照 POST /api/v1/snapshots 的响应数据。
 * 使用方：trigger 层 SnapshotController#list / #create（由 SnapshotService 读取各快照目录的 manifest.json 得到）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 快照列表项
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotSummaryDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 快照 ID（快照目录名），后续 rename/delete/plan/restore 均以此定位 */
    private String id;
    /** 用户可见名称；创建时未填则服务端生成默认名 */
    private String name;
    /** filename / full */
    private String type;
    /** 创建时间（ISO-8601 字符串，来自 manifest） */
    private String createdAt;
    /** 最后更新时间（epoch 毫秒）：按快照目录与 manifest 的修改时间计算 */
    private Long updatedAt;
    /** 创建快照时使用的 addons 根目录绝对路径 */
    private String sourceRoot;
    /** 快照记录的条目数（.vpk 个数），单位：个 */
    private Integer itemCount;
    /** 快照目录占用空间，单位：字节（按目录内文件累计） */
    private Long totalBytes;
    /** 快照目录绝对路径，供前端“打开目录”使用 */
    private String directory;
    /** 是否包含 addonlist.txt 快照（full 类型才可能为 true） */
    private Boolean hasAddonList;
    /** manifest.json 是否损坏/不可读；true 时 error 说明原因，其余字段多为空 */
    private Boolean corrupt;
    /** 损坏或读取失败原因，正常时为 null */
    private String error;
}
