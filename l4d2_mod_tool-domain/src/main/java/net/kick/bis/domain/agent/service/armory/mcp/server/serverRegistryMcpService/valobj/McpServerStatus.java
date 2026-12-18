package net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：A2S_INFO 服务器在线状态视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 服务器实时状态。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpServerStatus {

    /** 规范化后的服务器地址 host:port */
    private String address;
    /** 是否在线（A2S_INFO 查询成功） */
    private boolean online;
    /** 服务器名称；离线时为 null */
    private String name;
    /** 当前地图名；离线时为 null */
    private String map;
    /** 当前在线玩家数；离线时为 null */
    private Integer players;
    /** 最大玩家数；离线时为 null */
    private Integer maxPlayers;
    /** 查询耗时（毫秒）；离线时为 null */
    private Long pingMs;
    /** 离线/失败原因（中文）；在线时为 null */
    private String error;
}