package net.kick.bis.domain.network.service;

/*
 * 文件职责：全局 HTTP 代理设置、动态 ProxySelector 与连通性测试的领域实现。
 * 所属领域：network（网络访问）。
 * 关键依赖：IConfigStore（app_config）、JDK HttpClient（仅用于测试）。
 * 数据流：设置页保存 → app_config + 内存缓存；各 HTTP 客户端 → proxySelector() → 当前代理。
 */

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.network.model.valobj.NetworkProxySettings;
import net.kick.bis.domain.network.model.valobj.NetworkProxyTestResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * 全局 HTTP 代理服务。
 *
 * <p>生命周期：Spring 单例（@Service），启动时读取 app_config；设置保存后同步刷新内存缓存。
 * 线程安全：缓存为 volatile，读写切换是整体替换；ProxySelector 可被多个客户端并发调用。
 *
 * <p>持有的可变状态：{@link #cached}（当前代理设置）。
 */
@Slf4j
@Service
public class NetworkProxyService implements INetworkProxyService {

    /** 测试代理时访问的轻量 HTTPS 地址；有响应即说明代理链路已建立 */
    private static final String PROXY_TEST_URL = "https://api.github.com/rate_limit";

    /** 测试请求的连接与整体超时 */
    private static final Duration TEST_CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration TEST_REQUEST_TIMEOUT = Duration.ofSeconds(8);

    @Autowired
    private IConfigStore configStore;

    private volatile NetworkProxySettings cached;

    /** 无状态选择器，内部每次读取当前缓存设置 */
    private final ProxySelector selector = new DynamicProxySelector();

    /**
     * 启动时读取一次配置；数据库尚未就绪时保留 null，由首次 settings() 重试。
     * 副作用：只读 app_config。
     */
    @PostConstruct
    public void loadSettings() {
        try {
            cached = readSettings();
        } catch (Exception e) {
            // 数据库初始化可能晚于本 Bean 的 @PostConstruct，保留 null，首次请求时重试
            log.warn("读取网络代理配置失败，首次请求时重试", e);
        }
    }

    @Override
    public NetworkProxySettings settings() {
        NetworkProxySettings snapshot = cached;
        if (snapshot != null) {
            return snapshot;
        }
        synchronized (this) {
            snapshot = cached;
            if (snapshot == null) {
                try {
                    snapshot = readSettings();
                    cached = snapshot;
                } catch (Exception e) {
                    log.warn("读取网络代理配置失败，临时使用关闭状态", e);
                    snapshot = defaultSettings();
                }
            }
            return snapshot;
        }
    }

    @Override
    public NetworkProxySettings save(NetworkProxySettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("网络代理配置不能为空");
        }
        NetworkProxySettings next = settings.normalized();
        if (!next.isValid()) {
            throw new IllegalArgumentException("代理主机或端口不合法");
        }

        Config config = new Config();
        config.setNetworkProxyEnabled(next.isEnabled());
        config.setNetworkProxyHost(next.getHost());
        config.setNetworkProxyPort(next.getPort());
        configStore.save(config);

        cached = next;
        log.info("网络代理已{}: {}:{}", next.isEnabled() ? "开启" : "关闭",
                next.getHost(), next.getPort());
        return next;
    }

    @Override
    public ProxySelector proxySelector() {
        return selector;
    }

    @Override
    public NetworkProxyTestResult test(NetworkProxySettings settings) {
        NetworkProxySettings target = (settings == null ? settings() : settings).normalized();
        if (!target.isValid()) {
            return failed("代理主机或端口不合法");
        }

        ProxySelector testSelector = ProxySelector.of(
                new InetSocketAddress(target.getHost(), target.getPort()));
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(TEST_CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(testSelector)
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(PROXY_TEST_URL))
                .timeout(TEST_REQUEST_TIMEOUT)
                .header("User-Agent", "L4D2ModTool")
                .header("Accept", "application/vnd.github+json")
                .GET()
                .build();

        long start = System.nanoTime();
        try {
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            long latency = Math.max(1L, Duration.ofNanos(System.nanoTime() - start).toMillis());
            if (response.statusCode() == 407) {
                return failed("代理要求用户名密码认证，本工具暂不支持");
            }
            if (response.statusCode() >= 500) {
                return NetworkProxyTestResult.builder()
                        .ok(false)
                        .latencyMs(latency)
                        .message("代理已连接，但目标返回 HTTP " + response.statusCode())
                        .build();
            }
            return NetworkProxyTestResult.builder()
                    .ok(true)
                    .latencyMs(latency)
                    .message("代理可用（HTTP " + response.statusCode() + "）")
                    .build();
        } catch (HttpTimeoutException e) {
            return failed("连接代理超时，请确认 VPN/代理已启动，地址与端口正确");
        } catch (ConnectException e) {
            return failed("无法连接代理，请确认 VPN/代理已启动，地址与端口正确");
        } catch (UnknownHostException e) {
            return failed("无法解析代理主机，请检查地址");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return failed("代理测试被中断");
        } catch (IOException e) {
            String message = e.getMessage() == null ? "" : e.getMessage();
            if (message.contains("407")) {
                return failed("代理要求用户名密码认证，本工具暂不支持");
            }
            return failed("代理连接失败：" + message);
        } catch (Exception e) {
            return failed("代理连接失败：" + (e.getMessage() == null
                    ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    /** 从 app_config 读取并规范化；非法配置回退为关闭 + 默认地址，避免整个网络模块不可用 */
    private NetworkProxySettings readSettings() {
        Config config = configStore.get();
        NetworkProxySettings loaded = NetworkProxySettings.builder()
                .enabled(Boolean.TRUE.equals(config.getNetworkProxyEnabled()))
                .host(config.getNetworkProxyHost())
                .port(config.getNetworkProxyPort() == null
                        ? NetworkProxySettings.DEFAULT_PORT : config.getNetworkProxyPort())
                .build()
                .normalized();
        if (!loaded.isValid()) {
            log.warn("网络代理配置不合法，已回退为关闭状态: {}:{}", loaded.getHost(), loaded.getPort());
            return defaultSettings();
        }
        return loaded;
    }

    /** 关闭状态 + 默认地址 */
    private NetworkProxySettings defaultSettings() {
        return NetworkProxySettings.builder()
                .enabled(false)
                .host(NetworkProxySettings.DEFAULT_HOST)
                .port(NetworkProxySettings.DEFAULT_PORT)
                .build();
    }

    /** 失败结果统一不带耗时，避免前端展示无意义的 0 ms */
    private NetworkProxyTestResult failed(String message) {
        return NetworkProxyTestResult.builder().ok(false).message(message).build();
    }

    /**
     * 动态代理选择器：关闭时返回 NO_PROXY；本机回环地址始终直连。
     */
    private final class DynamicProxySelector extends ProxySelector {

        @Override
        public List<Proxy> select(URI uri) {
            NetworkProxySettings current = settings();
            if (!current.isEnabled() || isLoopback(uri)) {
                return List.of(Proxy.NO_PROXY);
            }
            return List.of(new Proxy(Proxy.Type.HTTP,
                    new InetSocketAddress(current.getHost(), current.getPort())));
        }

        @Override
        public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
            log.warn("代理连接失败: {} ({})", sa, ioe.getMessage());
        }
    }

    /** 判断目标是否为本机回环地址；避免本地 AI / 本地服务被送进 VPN 代理 */
    private boolean isLoopback(URI uri) {
        if (uri == null || uri.getHost() == null) {
            return false;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        return "localhost".equals(host)
                || "::1".equals(host)
                || "0:0:0:0:0:0:0:1".equals(host)
                || host.startsWith("127.");
    }
}
