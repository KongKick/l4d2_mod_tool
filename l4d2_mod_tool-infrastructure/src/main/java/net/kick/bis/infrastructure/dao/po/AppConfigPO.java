package net.kick.bis.infrastructure.dao.po;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 应用配置表（app_config）的持久化对象。
 *
 * <p>采用键值对结构，新增配置项不需要改表结构；
 * PO 只做表字段映射，与领域 Config 的转换由 repository 层完成。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@TableName("app_config")
public class AppConfigPO extends BasePO {

    /** 主键：配置键（如 addon_dir） */
    @TableId(value = "config_key", type = IdType.INPUT)
    private String configKey;

    /** 配置值（统一按字符串存储） */
    private String configValue;
}
