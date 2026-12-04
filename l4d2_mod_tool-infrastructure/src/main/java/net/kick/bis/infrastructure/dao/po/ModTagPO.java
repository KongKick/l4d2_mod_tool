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
 * Mod 标签主表（mod_tag）的持久化对象。
 *
 * <p>只保留一级标签；二级标签已拆到 mod_tag_secondary，通过 file_name 关联，
 * 便于按二级标签反查与统计。PO 只做表字段映射，与领域对象的转换由 repository 完成。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("mod_tag")
public class ModTagPO {

    /** 主键：VPK 文件名（小写，含扩展名） */
    @TableId(value = "file_name", type = IdType.INPUT)
    private String fileName;

    /** 一级标签：地图 / 人物 / 武器 / 其他 */
    private String primaryTag;

    /** 是否隐藏：true 时默认不在列表展示，仅影响界面，不影响游戏加载 */
    private boolean hidden;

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
