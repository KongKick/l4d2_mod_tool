package net.kick.bis.infrastructure.dao.po;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Mod 二级标签表（mod_tag_secondary）的持久化对象。
 *
 * <p>一条记录对应某个 Mod 的一个二级标签，联合主键为 (file_name, tag)；
 * 不再把标签列表序列化进主表，便于后续按标签反查与统计。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("mod_tag_secondary")
public class ModTagSecondaryPO {

    /** 所属 Mod 文件名（小写，含扩展名），与 mod_tag.file_name 对应 */
    private String fileName;

    /** 二级标签值 */
    private String tag;

    /** 展示顺序，从 0 开始 */
    private Integer sortNo;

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
