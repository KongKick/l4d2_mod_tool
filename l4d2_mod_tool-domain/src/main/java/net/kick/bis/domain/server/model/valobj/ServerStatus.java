package net.kick.bis.domain.server.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 服务器实时状态（A2S_INFO 查询结果），仅用于响应，不参与持久化。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerStatus {

    /** 规范化后的服务器地址（host:port），必有值 */
    private String address;
    /** 是否在线：A2S_INFO 查询成功为 true，超时/被拒为 false（此时 error 有值） */
    private boolean online;
    /** 服务器名称（A2S_INFO 中的 hostname），离线时为 null */
    private String name;
    /** 当前地图名（如 c8m1_apartment），离线时为 null */
    private String map;
    /** 当前在线玩家数，单位：人；离线时为 null */
    private Integer players;
    /** 最大玩家数，单位：人；离线时为 null */
    private Integer maxPlayers;
    /** 查询耗时，单位：毫秒；仅查询成功时有值，离线时为 null */
    private Long pingMs;
    /** 失败原因（中文），online=true 时为 null */
    private String error;
}
