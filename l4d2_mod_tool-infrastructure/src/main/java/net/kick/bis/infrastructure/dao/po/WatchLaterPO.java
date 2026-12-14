package net.kick.bis.infrastructure.dao.po;

/*
 * 文件职责：稍后再看表（watch_later）的持久化对象。
 * 所属层：infrastructure / 基础设施层，只做表字段映射。
 * 关键依赖：MyBatis-Plus 注解。
 * 数据流：WatchLaterRepositoryImpl ↔ watch_later 表；PO 与领域对象 WatchLaterItem 的转换在 repository 层完成。
 */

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
 * 稍后再看表（watch_later）的持久化对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("watch_later")
public class WatchLaterPO {

    /** 主键：工坊物品 ID（纯数字字符串） */
    @TableId(value = "published_file_id", type = IdType.INPUT)
    private String publishedFileId;

    /** 物品标题（加入时的快照） */
    private String title;

    /** 缩略图 URL（加入时的快照） */
    private String previewUrl;

    /** 作者名（加入时的快照） */
    private String creator;

    /** 物品类型：0=社区物品，2=收藏集 */
    private Integer fileType;

    /** 浏览次数（加入时的快照） */
    private Long views;

    /** 订阅数（加入时的快照） */
    private Long subscriptions;

    /** 收藏数（加入时的快照） */
    private Long favorited;

    /** 加入时间（ISO-8601 文本，重复加入不覆盖） */
    private String addedAt;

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