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
 * 最近连接记录表（recent_server）的持久化对象。
 *
 * <p>以地址为主键，建表时使用 COLLATE NOCASE，保证同一地址不同大小写只保留一条；
 * PO 只做表字段映射，与领域 RecentServer 的转换由 repository 层完成。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("recent_server")
public class RecentServerPO {

    /** 主键：规范化后的服务器地址 host:port（大小写不敏感） */
    @TableId(value = "address", type = IdType.INPUT)
    private String address;

    /** 显示名称 */
    private String name;

    /** 最近一次连接时间，epoch 毫秒 */
    private Long lastConnectedAt;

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
