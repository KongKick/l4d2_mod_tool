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
 * 问题 Mod 排查明细表（problem_scan_item）的持久化对象。
 *
 * <p>用 list_type 区分条目属于哪个集合（原始启用 / 本轮候选 / 本轮禁用 / 本轮启用 / 已禁用 / 可疑项），
 * 同一文件在不同集合中各占一行，读取时按 list_type + sort_no 还原为多个列表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("problem_scan_item")
public class ProblemScanItemPO {

    /** 自增主键 */
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属会话 ID（固定为 current） */
    private String sessionId;

    /** 所属集合类型：original_enabled / current_candidates / current_disabled / current_enabled / applied_disabled / suspicious */
    private String listType;

    /** 集合内顺序，从 0 开始 */
    private Integer sortNo;

    /** .vpk 文件名（含扩展名） */
    private String fileName;

    /** 文件绝对路径 */
    private String filePath;

    /** 文件大小，单位字节 */
    private Long sizeBytes;

    /** 最后修改时间，epoch 毫秒 */
    private Long lastModified;

    /** Mod 标题 */
    private String title;

    /** 一级标签（排查时的快照值） */
    private String primaryTag;

    /** 二级标签，JSON 数组字符串（排查快照，不参与查询） */
    private String secondaryTags;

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
