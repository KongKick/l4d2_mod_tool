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
 * 收藏服务器表（server）的持久化对象。
 *
 * <p>PO 只做表字段映射，与领域 SavedServer 的转换由 repository 层完成。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@TableName("server")
public class ServerPO extends BasePO{

    /** 主键：记录 ID（UUID） */
    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    /** 显示名称 */
    private String name;

    /** 规范化后的地址 host:port */
    private String address;

    /** 排序权重，越大越靠前 */
    private Integer weight;
}
