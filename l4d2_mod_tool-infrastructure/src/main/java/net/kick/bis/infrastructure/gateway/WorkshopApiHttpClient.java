package net.kick.bis.infrastructure.gateway;

/*
 * 文件职责：IWorkshopHttpClient 的 Apache HttpClient 5 实现，按“工坊 DNS”设置解析工坊 API 域名。
 * 所属层：基础设施层（infrastructure.gateway）—— 外部 HTTP 网关。
 * 关键依赖：Apache HttpClient 5、IConfigStore、WorkshopDnsSettings、WorkshopDnsLookup。
 * 数据流：工坊数据源 → 本客户端 → 按当前 DNS 模式解析域名 → 返回状态码与 UTF-8 文本。
 */

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.network.model.valobj.NetworkProxySettings;
import net.kick.bis.domain.network.model.valobj.WorkshopDnsSettings;
import net.kick.bis.domain.network.service.INetworkProxyService;
import net.kick.bis.domain.workshop.adapter.port.IWorkshopHttpClient;
import net.kick.bis.types.enums.WorkshopDnsModeEnum;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.DefaultRedirectStrategy;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.impl.routing.SystemDefaultRoutePlanner;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.TimeValue;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

/**
 * 支持自定义 DNS 的工坊 API HTTP 客户端。
 *
 * <p>每套 DNS 设置对应一个连接池；保存新的工坊 DNS 后，下一次请求会创建新连接池并关闭旧池的空闲连接，
 * 已经发出的请求继续使用旧连接，不会被强行中断。请求 URL、Host、TLS SNI 与证书校验保持原样。
 *
 * <p>生命周期：Spring 单例（@Component），进程退出时关闭当前连接池。
 * 线程安全：holder 为 volatile，切换连接池时用锁串行化；Apache HttpClient 与连接池本身线程安全。
 *
 * <p>持有的可变状态：{@link #holder}（当前 DNS 设置对应的客户端与连接池）。
 */
@Slf4j
@Component
public class WorkshopApiHttpClient implements IWorkshopHttpClient {

    private static final int CONNECT_TIMEOUT_SECONDS = 10;
    private static final int RESPONSE_TIMEOUT_SECONDS = 30;
    private static final String USER_AGENT = "L4D2ModTool";

    @Autowired
    private IConfigStore configStore;

    @Autowired
    private INetworkProxyService networkProxyService;

    private final Object lock = new Object();

    private volatile ClientHolder holder;

    @Override
    public Response get(String url) throws IOException {
        HttpGet request = new HttpGet(url);
        return execute(request);
    }

    @Override
    public Response postJson(String url, String jsonBody) throws IOException {
        HttpPost request = new HttpPost(url);
        request.setEntity(new StringEntity(jsonBody, ContentType.APPLICATION_JSON));
        return execute(request);
    }

    private Response execute(HttpUriRequestBase request) throws IOException {
        request.setHeader("User-Agent", USER_AGENT);
        request.setHeader("Accept", "application/json");
        request.setConfig(RequestConfig.custom()
                .setConnectTimeout(Timeout.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                .setResponseTimeout(Timeout.ofSeconds(RESPONSE_TIMEOUT_SECONDS))
                .build());

        ClientHolder current = currentClient();
        try (CloseableHttpResponse response = current.client().execute(request)) {
            HttpEntity entity = response.getEntity();
            String body = entity == null ? "" : EntityUtils.toString(entity, StandardCharsets.UTF_8);
            return new Response(response.getCode(), body);
        } catch (org.apache.hc.core5.http.ParseException e) {
            throw new IOException("读取工坊响应失败", e);
        }
    }

    /**
     * 取当前 DNS 设置对应的客户端；设置变化时换新连接池。
     *
     * <p>配置读取失败时回退系统 DNS，避免一个坏配置让整个工坊页面不可用。
     */
    private ClientHolder currentClient() {
        WorkshopDnsSettings settings;
        try {
            settings = WorkshopDnsSettings.from(configStore.get());
        } catch (Exception e) {
            log.warn("读取工坊 DNS 配置失败，临时使用系统 DNS", e);
            settings = new WorkshopDnsSettings(WorkshopDnsModeEnum.SYSTEM, "");
        }
        String server = settings.resolveServer();
        NetworkProxySettings proxy = networkProxyService.settings();
        // 代理开启时目标域名由代理解析，客户端侧自定义 DNS 不再参与，避免解析代理主机时误用公共 DNS
        String resolverServer = proxy.isEnabled() ? "" : server;
        String key = settings.mode().getValue() + "|" + server + "|" + proxy.cacheKey();

        ClientHolder current = holder;
        if (current != null && current.key().equals(key)) {
            return current;
        }
        synchronized (lock) {
            current = holder;
            if (current != null && current.key().equals(key)) {
                return current;
            }
            ClientHolder next = build(key, resolverServer);
            holder = next;
            if (current != null) {
                // 只关闭空闲连接，在途请求继续用旧连接完成
                current.manager().closeIdle(TimeValue.ofMilliseconds(0));
            }
            log.info("工坊网络客户端已切换: DNS={} ({})，代理={}",
                    settings.mode().getValue(), server.isBlank() ? "系统 DNS" : server,
                    proxy.isEnabled() ? proxy.getHost() + ":" + proxy.getPort() : "关闭");
            return next;
        }
    }

    /** 按 DNS 服务器构建独立连接池；server 为空表示跟随系统 resolver */
    private ClientHolder build(String key, String server) {
        DnsResolver resolver = new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                if (server == null || server.isBlank()) {
                    return InetAddress.getAllByName(host);
                }
                return WorkshopDnsLookup.resolveA(host, server);
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                // 保留原域名，TLS SNI 与证书校验都依赖请求 URI 的 Host
                return host;
            }
        };
        PoolingHttpClientConnectionManager manager = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(resolver)
                .setMaxConnTotal(32)
                .setMaxConnPerRoute(16)
                .build();
        CloseableHttpClient client = HttpClients.custom()
                .setConnectionManager(manager)
                // 动态 ProxySelector：代理开关或地址变化后，新请求自动走新路径
                .setRoutePlanner(new SystemDefaultRoutePlanner(networkProxyService.proxySelector()))
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectTimeout(Timeout.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                        .setResponseTimeout(Timeout.ofSeconds(RESPONSE_TIMEOUT_SECONDS))
                        .build())
                .setRedirectStrategy(DefaultRedirectStrategy.INSTANCE)
                .build();
        return new ClientHolder(key, client, manager);
    }

    @PreDestroy
    public void shutdown() {
        ClientHolder current = holder;
        if (current != null) {
            try {
                current.client().close();
            } catch (IOException e) {
                log.warn("关闭工坊 HTTP 连接池失败", e);
            }
        }
    }

    private record ClientHolder(String key, CloseableHttpClient client,
                                PoolingHttpClientConnectionManager manager) {
    }
}
