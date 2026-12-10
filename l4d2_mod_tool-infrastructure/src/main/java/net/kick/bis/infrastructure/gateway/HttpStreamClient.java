package net.kick.bis.infrastructure.gateway;

/*
 * 文件职责：IHttpStreamClient 的 Apache HttpClient 5 实现，通过自定义 DnsResolver 把 Steam CDN 域名
 *          解析到优选 IP，同时保留请求 URI 的 Host、TLS SNI 与证书校验。
 * 所属层：基础设施层（infrastructure.gateway）—— 外部 HTTP 网关。
 * 关键依赖：Apache HttpClient 5、IHttpStreamClient（domain 端口）。
 * 数据流：URL + preferredIp → 按 IP 复用连接池 → 返回状态码、Content-Length、Content-Type 与响应流。
 */

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient;
import net.kick.bis.domain.network.service.INetworkProxyService;
import net.kick.bis.types.common.Constants;
import org.apache.hc.client5.http.ConnectTimeoutException;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.HttpHostConnectException;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.DefaultRedirectStrategy;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.impl.routing.SystemDefaultRoutePlanner;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.URI;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 支持优选 IP 的 HTTP 流客户端。
 *
 * <p>每个 preferredIp 对应一个独立连接池：同一 IP 的图片与下载复用 TLS 连接，避免每张图重新握手。
 * DnsResolver 只对 cdn.steamusercontent.com / images.steamusercontent.com 返回优选 IP，
 * 其他域名仍走系统 DNS；请求 URI 不变，因此 Host 头、SNI 和证书校验都按原域名执行。
 *
 * <p>生命周期：Spring 单例（@Component），进程退出时关闭全部连接池。
 * 线程安全：连接池 Map 为 ConcurrentHashMap，HttpClient 本身线程安全。
 *
 * <p>持有的可变状态：{@link #clients}（按 IP 缓存的连接池，数量受优选 IP 变化次数限制）。
 */
@Slf4j
@Component
public class HttpStreamClient implements IHttpStreamClient {

    /** 与浏览器一致的 UA，避免 CDN 对非浏览器 UA 做额外限制 */
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    /** 直连连接池的键；优选 IP 本身作为其他键 */
    private static final String DIRECT_KEY = "direct";

    /** 每个优选 IP 一个连接池；生成新 IP 时创建，旧池保留少量，避免频繁切换反复握手 */
    private final Map<String, CloseableHttpClient> clients = new ConcurrentHashMap<>();

    @Autowired
    private INetworkProxyService networkProxyService;

    @Override
    public HttpStreamResponse get(String url, String preferredIp, String rangeHeader,
                                  int responseTimeoutSeconds) throws IOException {
        CloseableHttpClient client = clients.computeIfAbsent(key(preferredIp),
                ignored -> buildClient(preferredIp));
        HttpGet request = new HttpGet(url);
        boolean steamCdn = isSteamCdnHost(URI.create(url).getHost());
        request.setHeader("User-Agent", USER_AGENT);
        if (steamCdn) {
            // Steam 工坊图片/文件需要 Referer；普通直链不加，避免触发其他站点的防盗链策略
            request.setHeader("Referer", "https://steamcommunity.com/");
        }
        request.setHeader("Accept", "*/*");
        // 禁止传输压缩：下载要按 Content-Length 展示进度，图片也不需要二次解压
        request.setHeader("Accept-Encoding", "identity");
        if (rangeHeader != null && !rangeHeader.isBlank()) {
            request.setHeader("Range", rangeHeader);
        }
        request.setConfig(RequestConfig.custom()
                .setConnectTimeout(Timeout.ofSeconds(10))
                .setResponseTimeout(Timeout.ofSeconds(Math.max(1, responseTimeoutSeconds)))
                .build());

        CloseableHttpResponse response;
        try {
            response = client.execute(request);
        } catch (IOException e) {
            throw translate(e);
        }

        HttpEntity entity = response.getEntity();
        int statusCode = response.getCode();
        if (entity == null) {
            response.close();
            return new HttpStreamResponse(statusCode, 0, null, InputStream.nullInputStream());
        }
        InputStream body;
        try {
            body = entity.getContent();
        } catch (IOException e) {
            response.close();
            throw e;
        }
        long contentLength = Math.max(0, entity.getContentLength());
        String contentType = entity.getContentType();
        // 只关闭响应，不关闭共享连接池；响应流读完/关闭后连接可复用
        InputStream wrapped = new FilterInputStream(body) {
            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    response.close();
                }
            }
        };
        return new HttpStreamResponse(statusCode, contentLength, contentType, wrapped);
    }

    @Override
    public void release(String preferredIp) {
        CloseableHttpClient client = clients.remove(key(preferredIp));
        if (client != null) {
            try {
                client.close();
            } catch (IOException e) {
                log.warn("关闭优选 IP 连接池失败: {}", preferredIp, e);
            }
        }
    }

    /** 按 preferredIp 构建连接池；DnsResolver 只改写两个 Steam CDN 域名 */
    private CloseableHttpClient buildClient(String preferredIp) {
        boolean usePreferredIp = preferredIp != null && !preferredIp.isBlank();
        DnsResolver resolver = new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws java.net.UnknownHostException {
                if (usePreferredIp && isSteamCdnHost(host)) {
                    return new InetAddress[]{InetAddress.getByName(preferredIp)};
                }
                return InetAddress.getAllByName(host);
            }

            @Override
            public String resolveCanonicalHostname(String host) throws java.net.UnknownHostException {
                // 保留原域名即可：TLS SNI 与证书校验都依赖请求 URI 的 Host
                return host;
            }
        };
        return HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(resolver)
                        .setMaxConnTotal(32)
                        .setMaxConnPerRoute(16)
                        .build())
                // 动态 ProxySelector：代理开启时由代理服务器解析目标，优选 IP 仅保留在直连路径
                .setRoutePlanner(new SystemDefaultRoutePlanner(networkProxyService.proxySelector()))
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectTimeout(Timeout.ofSeconds(10))
                        .setResponseTimeout(Timeout.ofSeconds(30))
                        .build())
                // 与旧实现的 Redirect.ALWAYS 对齐：Steam CDN 可能 302 到实际边缘节点
                .setRedirectStrategy(DefaultRedirectStrategy.INSTANCE)
                .build();
    }

    /** 把 Apache 的连接异常转成 JDK 标准异常，下载模块的中文错误提示才能复用 */
    private IOException translate(IOException e) {
        if (e instanceof ConnectTimeoutException) {
            return new SocketTimeoutException("连接超时");
        }
        if (e instanceof HttpHostConnectException) {
            return new ConnectException("连接失败");
        }
        return e;
    }

    private boolean isSteamCdnHost(String host) {
        if (host == null) {
            return false;
        }
        String lower = host.toLowerCase();
        return Constants.STEAM_CDN_HOST.equals(lower) || Constants.STEAM_IMAGE_HOST.equals(lower);
    }

    private String key(String preferredIp) {
        return preferredIp == null || preferredIp.isBlank() ? DIRECT_KEY : preferredIp;
    }

    @PreDestroy
    public void shutdown() {
        for (Map.Entry<String, CloseableHttpClient> entry : clients.entrySet()) {
            try {
                entry.getValue().close();
            } catch (IOException e) {
                log.warn("关闭 HTTP 连接池失败: {}", entry.getKey(), e);
            }
        }
        clients.clear();
    }
}
