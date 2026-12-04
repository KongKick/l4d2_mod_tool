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
 * 收藏服务器表（server）的持久化对象。
 *
 * <p>PO 只做表字段映射，与领域 SavedServer 的转换由 repository 层完成。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("server")
public class ServerPO {

    /** 主键：记录 ID（UUID） */
    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    /** 显示名称 */
    private String name;

    /** 规范化后的地址 host:port */
    private String address;

    /** 排序权重，越大越靠前 */
    private Integer weight;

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
