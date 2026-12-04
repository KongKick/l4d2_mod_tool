package net.kick.bis.domain.server.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 最近连接过的服务器记录。
 *
 * <p>对应 SQLite 的 recent_server 表（字段转换由 infrastructure 的 repository 完成）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecentServer {

    /** 显示名称；直连时未填名称则等于规范化地址 */
    private String name;
    /** 规范化后的服务器地址（host:port），作为最近列表去重键（忽略大小写） */
    private String address;
    /** 最近一次连接时间，单位：epoch 毫秒（System.currentTimeMillis） */
    private Long lastConnectedAt;
}
