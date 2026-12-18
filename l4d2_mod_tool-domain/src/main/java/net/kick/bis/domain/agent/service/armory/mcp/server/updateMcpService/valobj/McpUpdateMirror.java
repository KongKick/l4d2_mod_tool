package net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：安装包下载源视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 安装包下载源。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpUpdateMirror {

    /** 展示名，如「GitCode 国内」「GitHub 直连」「ghfast.top 镜像」 */
    private String label;
    /** 下载地址：direct=true 为完整安装包地址；direct=false 为镜像前缀 */
    private String url;
    /** true 表示 url 是完整安装包地址，false 表示镜像前缀 */
    private boolean direct;
    /** 延迟毫秒数：0 尚未测速，-1 超时/不可用 */
    private long latencyMs;
}