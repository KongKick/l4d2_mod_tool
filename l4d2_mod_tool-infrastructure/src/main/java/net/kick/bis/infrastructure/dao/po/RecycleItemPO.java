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
 * 回收站条目索引（recycle_item）的持久化对象。
 *
 * <p>磁盘是真相来源：条目本体在回收站目录下，本表只做列表索引；
 * 索引丢失时由服务层按目录重建。不存文件清单，避免大条目撑爆表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("recycle_item")
public class RecycleItemPO {

    /** 主键：条目 ID（时间戳 + 随机串），同时是回收站内目录名 */
    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    /** 条目类型：mod / snapshot / backup */
    private String kind;

    /** 展示名称：Mod 标题或快照名称 */
    private String title;

    /** 原始文件名（Mod）或快照 ID */
    private String originalName;

    /** 原始绝对路径 */
    private String originalPath;

    /** Mod 原位置：root / disabled / workshop；快照为 null */
    private String originalLocation;

    /** 原 addons 根目录，恢复时用于提示路径是否仍然有效 */
    private String originalRoot;

    /** 占用字节数 */
    private Long sizeBytes;

    /** 条目内文件数 */
    private Integer fileCount;

    /** 回收站内目录绝对路径 */
    private String payloadDir;

    /** 小体积元数据快照（标签、隐藏、addonlist 位次、快照摘要），JSON 字符串 */
    private String metaJson;

    /** 移入回收站时间（ISO-8601） */
    private String deletedAt;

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
