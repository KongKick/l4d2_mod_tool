package net.kick.bis.infrastructure.dao.po;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 快照索引表（snapshot）的持久化对象。
 *
 * <p>只索引 manifest.json 的摘要字段，payload.zip、addonlist.txt 等文件仍在快照目录中；
 * 目的是让列表接口避免逐目录读取清单并递归统计体积。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("snapshot")
public class SnapshotPO {

    /** 主键：快照 ID（目录名，形如 snap_20260101_120000_xxxxxxxx） */
    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    /** 用户可见名称 */
    private String name;

    /** 快照类型：filename（仅文件名）/ full（完整备份） */
    private String type;

    /** manifest 中的创建时间（ISO-8601 字符串） */
    private String createdAt;

    /** 创建快照时使用的 addons 根目录 */
    private String sourceRoot;

    /** 快照记录的 .vpk 条目数 */
    private Integer itemCount;

    /** 快照目录占用空间（含 payload.zip），单位字节 */
    private Long totalBytes;

    /** 快照目录绝对路径 */
    private String directory;

    /** 是否包含 addonlist.txt 快照 */
    private Boolean hasAddonList;

    /** 创建时间：插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 最后更新时间：插入/更新时自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 逻辑删除标记：false 未删除，true 已删除 */
    @TableLogic
    @Builder.Default
    private Boolean deleted = false;
}
