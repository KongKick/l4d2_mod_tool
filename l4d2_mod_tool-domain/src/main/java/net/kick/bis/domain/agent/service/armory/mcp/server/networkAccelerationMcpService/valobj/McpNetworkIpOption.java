package net.kick.bis.domain.agent.service.armory.mcp.server.networkAccelerationMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：Steam CDN 优选 IP 候选节点的精简视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个 Steam CDN 候选 IP。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpNetworkIpOption {

    /** IPv4 或 IPv6 字面量 */
    private String ip;

    /** 分类，例如「steam官方-新加坡」「手动指定」 */
    private String category;

    /** TCP 握手延迟，毫秒；未测或不可达时为 null */
    private Integer latencyMs;

    /** 下载测速结果，字节/秒；未测或失败时为 null */
    private Long speedBytesPerSec;
}