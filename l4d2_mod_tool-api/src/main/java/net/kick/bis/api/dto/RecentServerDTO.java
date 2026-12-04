package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：最近连接过的服务器记录，作为 ServerStorageDTO#recent 的元素，也是 POST /api/v1/servers/join 的响应数据。
 * 使用方：trigger 层 ServerController#storage / #join（由 ServerRegistryService 维护，最近记录去重后插到首位）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 最近连接的服务器
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecentServerDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 显示名称；直连时未填名称则等于规范化地址 */
    private String name;
    /** 规范化后的服务器地址（host:port），作为最近列表去重键（忽略大小写） */
    private String address;
    /** 最近一次连接时间，单位：epoch 毫秒（System.currentTimeMillis） */
    private Long lastConnectedAt;
}
