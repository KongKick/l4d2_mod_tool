package net.kick.bis.domain.snapshot.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.SnapshotTypeEnum;

/**
 * 快照列表项 / 创建快照的返回结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotSummary {

    /** 快照 ID（快照目录名），后续 rename/delete/plan/restore 均以此定位 */
    private String id;
    /** 用户可见名称；创建时未填则服务端生成默认名 */
    private String name;
    /** 快照类型：仅文件名 / 完整文件 */
    private SnapshotTypeEnum type;
    /** 创建时间（ISO-8601 字符串，来自 manifest） */
    private String createdAt;
    /** 最后更新时间（epoch 毫秒）：取目录与 manifest 的较新修改时间，仅列表查询时填充，不写入索引 */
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
