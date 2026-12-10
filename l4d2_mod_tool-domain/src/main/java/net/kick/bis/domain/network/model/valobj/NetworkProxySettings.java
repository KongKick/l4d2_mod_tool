package net.kick.bis.domain.network.model.valobj;

/*
 * 文件职责：全局 HTTP 代理设置值对象，供设置页、代理选择器与网络客户端共用。
 * 所属领域：network（网络访问）。
 * 关键依赖：无。
 * 数据流：app_config → NetworkProxyService → JDK / Apache HTTP 客户端。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 全局 HTTP 代理设置。
 *
 * <p>只支持 HTTP 代理，不包含认证信息；本地 Clash / V2Ray 等 VPN 客户端通常会在
 * 127.0.0.1:7890 暴露 HTTP 代理，用户也可以填写其他主机与端口。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkProxySettings {

    /** 默认代理主机，覆盖大多数本地 VPN 客户端 */
    public static final String DEFAULT_HOST = "127.0.0.1";

    /** 默认代理端口，Clash 的 HTTP 代理默认端口 */
    public static final int DEFAULT_PORT = 7890;

    /** 是否启用全局 HTTP 代理 */
    private boolean enabled;

    /** 代理主机：IPv4、IPv6 或域名 */
    private String host;

    /** 代理端口 */
    private int port;

    /**
     * 规范化空值：主机为空时回退 127.0.0.1，端口为 0 时回退 7890。
     *
     * <p>只处理缺失值，不吞掉非法端口；非法端口仍由 {@link #isValid()} 拒绝。
     *
     * @return 新的设置对象，不修改当前对象
     */
    public NetworkProxySettings normalized() {
        String nextHost = host == null ? "" : host.trim();
        if (nextHost.isEmpty()) {
            nextHost = DEFAULT_HOST;
        }
        int nextPort = port == 0 ? DEFAULT_PORT : port;
        return NetworkProxySettings.builder()
                .enabled(enabled)
                .host(nextHost)
                .port(nextPort)
                .build();
    }

    /**
     * 校验代理地址与端口。
     *
     * <p>主机不允许带协议、路径或空白，避免用户把完整 URL 填进主机框。
     *
     * @return 地址与端口合法时返回 true
     */
    public boolean isValid() {
        if (host == null) {
            return false;
        }
        String value = host.trim();
        if (value.isEmpty() || value.length() > 255) {
            return false;
        }
        if (value.contains("://") || value.contains("/") || value.contains("\\")
                || value.chars().anyMatch(Character::isWhitespace)) {
            return false;
        }
        return port >= 1 && port <= 65535;
    }

    /**
     * 客户端缓存键：代理设置变化时，需要重建带自定义 DNS / 连接池的客户端。
     *
     * @return 仅包含影响连接路径的字段
     */
    public String cacheKey() {
        return enabled + "|" + host + ":" + port;
    }
}
