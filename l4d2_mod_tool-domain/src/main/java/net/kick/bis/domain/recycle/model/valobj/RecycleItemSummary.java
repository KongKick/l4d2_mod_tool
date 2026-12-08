package net.kick.bis.domain.recycle.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.RecycleKindEnum;

/**
 * 回收站条目摘要（列表项）。
 *
 * <p>来自 SQLite 索引；清单缺失或损坏时 corrupt=true，只允许彻底删除。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleItemSummary {

    /** 条目 ID */
    private String id;
    /** 类型：mod / snapshot / backup */
    private RecycleKindEnum kind;
    /** 展示名称 */
    private String title;
    /** 原始文件名或快照 ID */
    private String originalName;
    /** 原始绝对路径 */
    private String originalPath;
    /** Mod 原位置：root / disabled / workshop；快照为 null */
    private String originalLocation;
    /** 原 addons 根目录 */
    private String originalRoot;
    /** 占用字节数 */
    private long sizeBytes;
    /** 条目内文件数 */
    private int fileCount;
    /** 回收站内目录绝对路径 */
    private String payloadDir;
    /** 移入回收站时间（ISO-8601） */
    private String deletedAt;
    /** 记录创建时间（ISO-8601），用于列表排序 */
    private String createdAt;
    /** 记录最后更新时间（ISO-8601），用于列表排序 */
    private String updatedAt;
    /** 条目目录或清单是否缺失/损坏；true 时只能彻底删除 */
    private boolean corrupt;
    /** 损坏原因，正常为 null */
    private String error;
}
