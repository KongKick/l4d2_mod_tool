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
 * 应用配置表（app_config）的持久化对象。
 *
 * <p>采用键值对结构，新增配置项不需要改表结构；
 * PO 只做表字段映射，与领域 Config 的转换由 repository 层完成。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("app_config")
public class AppConfigPO {

    /** 主键：配置键（如 addon_dir） */
    @TableId(value = "config_key", type = IdType.INPUT)
    private String configKey;

    /** 配置值（统一按字符串存储） */
    private String configValue;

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
