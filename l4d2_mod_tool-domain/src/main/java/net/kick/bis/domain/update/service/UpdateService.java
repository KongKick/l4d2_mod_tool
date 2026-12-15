package net.kick.bis.domain.update.service;

/*
 * 文件职责：版本检查与安装包下载实现：优先调用 GitCode 仓库的 Release API，失败后回退 GitHub，
 *          并把结果与下载进度缓存到内存。
 * 所属领域：update。
 * 关键依赖：java.net.http.HttpClient（连接 5 秒 / 请求 8 秒超时）、Jackson、Constants 中的接口地址、
 *          DataDirs（安装包落地目录）、IUpdateEventPublisher（SSE 广播）。
 * 数据流：后端启动任务 → 子线程调 check() → 写 volatile 缓存 → trigger 层接口读取；
 *         前端点「下载更新」→ startDownload(String) → 下载线程写 <数据目录>/updates/<assetName> → 广播进度。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.network.service.INetworkProxyService;
import net.kick.bis.domain.update.adapter.port.IUpdateEventPublisher;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.model.valobj.UpdateMirror;
import net.kick.bis.domain.update.model.valobj.UpdateProgress;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.DataDirs;
import net.kick.bis.types.enums.UpdateCheckStateEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 版本检查与安装包下载实现。
 *
 * <p>检查顺序：GitCode 直连 → GitHub 直连 → ghproxy 转发 GitHub API。
 * GitCode 走独立直连 HttpClient，避免用户为 GitHub 配置的代理把国内流量也带走；
 * GitHub 仍复用全局代理选择器。超时或网络异常不会抛出，而是转成 {@code error} 结果，
 * 前端据此保持安静（不误报、不误亮红点）。
 *
 * <p>安装包下载同样走本服务：不打开浏览器，直接落盘到数据目录的 updates 子目录，
 * 前端拿到路径后交给 Tauri 侧执行安装程序。
 *
 * <p>生命周期：Spring 单例（@Service），内部持有可复用的 HttpClient。
 * 线程安全：{@code current} / {@code progress} 为 volatile 引用，整体替换而不改写内部字段；
 * {@code checking} 用 CAS 保证同一时刻只有一次真实网络请求；下载线程只有一个。
 *
 * <p>持有的可变状态：最近一次检查结果、最近一次下载进度、是否正在检查、下载取消标记。
 */
@Slf4j
@Service
public class UpdateService implements IUpdateService {

    /** 连接建立超时：更新源被墙时通常卡在 TCP 握手，5 秒足够判定不可达 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** 单次请求超时：覆盖 DNS 解析、握手与响应读取全程 */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    /** 安装包下载超时：文件可能有几十 MB，给足时间 */
    private static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(30);

    /** 下载源测速超时：与参考项目保持一致，3 秒内没有响应就按「超时」展示 */
    private static final Duration MIRROR_PROBE_TIMEOUT = Duration.ofSeconds(3);

    /**
     * ghproxy 的 GitHub 安装包镜像前缀。
     *
     * <p>这些前缀只用于转发 GitHub 直链；GitCode 国内直链和 GitHub 直链由 {@link #mirrors()}
     * 动态补在列表最前，不混进此前缀列表。顺序只影响下拉框初始排序，最终默认项由前端按测速结果选择。
     */
    private static final List<String> MIRROR_URLS = List.of(
            "https://ghfast.top/",
            "https://gh-proxy.com/",
            "https://ghproxy.net/",
            "https://gh.acmsz.top/",
            "https://hk.gh-proxy.com/"
    );

    /** 进度节流：约 5 次/秒，避免刷爆 SSE */
    private static final long PROGRESS_INTERVAL_NANOS = 200_000_000L;

    /** GitCode 专用直连选择器：不走用户为 GitHub 配置的代理 */
    private static final ProxySelector NO_PROXY_SELECTOR = new ProxySelector() {
        @Override
        public List<Proxy> select(URI uri) {
            return List.of(Proxy.NO_PROXY);
        }

        @Override
        public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
            // 直连失败由 HttpClient 的异常路径处理，这里无需额外记录
        }
    };

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IUpdateEventPublisher eventPublisher;

    @Autowired
    private INetworkProxyService networkProxyService;

    private HttpClient httpClient;

    private HttpClient probeHttpClient;

    /** GitCode 专用客户端：直连国内，不受 GitHub 代理影响 */
    private HttpClient directHttpClient;

    private HttpClient directProbeHttpClient;

    /**
     * 初始化四个 HttpClient；代理选择器在每次请求时读取当前设置，
     * 因此用户切换代理后不需要重启后端。
     * 副作用：创建 JDK HttpClient 实例。
     */
    @PostConstruct
    public void initHttpClients() {
        httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(networkProxyService.proxySelector())
                .build();
        // 测速专用客户端：连接与请求都用 3 秒，避免慢镜像拖住整个下拉框
        probeHttpClient = HttpClient.newBuilder()
                .connectTimeout(MIRROR_PROBE_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(networkProxyService.proxySelector())
                .build();
        directHttpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(NO_PROXY_SELECTOR)
                .build();
        directProbeHttpClient = HttpClient.newBuilder()
                .connectTimeout(MIRROR_PROBE_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(NO_PROXY_SELECTOR)
                .build();
    }

    /** 最近一次检查结果；未检查过时为 pending */
    private volatile UpdateCheckResult current = UpdateCheckResult.pending();

    /** 最近一次下载进度；未下载过时为 idle */
    private volatile UpdateProgress progress = UpdateProgress.idle();

    /** 防止并发重复请求：启动任务与用户手动触发可能撞在一起 */
    private final AtomicBoolean checking = new AtomicBoolean(false);

    /** 下载线程是否在跑：保证同一时刻只有一个安装包下载 */
    private final AtomicBoolean downloading = new AtomicBoolean(false);

    /** 下载取消标记：下载循环在每个缓冲区周期检查 */
    private final AtomicBoolean downloadCancelled = new AtomicBoolean(false);

    @Override
    public UpdateCheckResult check() {
        if (!checking.compareAndSet(false, true)) {
            // 已有请求在跑，直接返回当前结果，避免叠加超时时间
            return current;
        }
        try {
            UpdateCheckResult result = requestLatestRelease();
            current = result;
            if (result.getState() == UpdateCheckStateEnum.OK) {
                log.info("检查更新完成，最新版本 {}", result.getLatestVersion());
            } else {
                log.warn("检查更新失败：{}", result.getMessage());
            }
            return result;
        } finally {
            checking.set(false);
        }
    }

    @Override
    public UpdateCheckResult current() {
        return current;
    }

    @Override
    public UpdateProgress progress() {
        return progress;
    }

    @Override
    public List<UpdateMirror> mirrors() {
        return mirrors(current);
    }

    private List<UpdateMirror> mirrors(UpdateCheckResult result) {
        if (result == null || StringUtils.isBlank(result.getAssetUrl())) {
            return List.of(UpdateMirror.builder()
                    .label("自动选择")
                    .url("")
                    .direct(true)
                    .latencyMs(0L)
                    .build());
        }

        List<UpdateMirror> mirrors = new ArrayList<>();
        // GitCode 国内直链：检查结果来自 GitCode 时 assetUrl 本身就是 GitCode；
        // 来自 GitHub 时按 tag + 文件名补出 GitCode 地址。
        String gitCodeUrl = isGitCodeUrl(result.getAssetUrl())
                ? result.getAssetUrl() : gitCodeAssetUrl(result);
        if (StringUtils.isNotBlank(gitCodeUrl)) {
            mirrors.add(directMirror("GitCode 国内", gitCodeUrl));
        }

        // GitHub 直链：检查结果来自 GitHub 时直接用 assetUrl；来自 GitCode 时按 tag + 文件名补出。
        String githubUrl = isGitHubUrl(result.getAssetUrl())
                ? result.getAssetUrl() : githubAssetUrl(result);
        if (StringUtils.isNotBlank(githubUrl)) {
            mirrors.add(directMirror("GitHub 直连", githubUrl));
        }

        for (String prefix : MIRROR_URLS) {
            mirrors.add(UpdateMirror.builder()
                    .label(mirrorLabel(prefix))
                    .url(prefix)
                    .direct(false)
                    .latencyMs(0L)
                    .build());
        }
        return mirrors;
    }

    @Override
    public List<UpdateMirror> probeMirrors() {
        UpdateCheckResult result = current;
        List<UpdateMirror> sources = mirrors(result);
        List<CompletableFuture<UpdateMirror>> tasks = sources.stream()
                .map(source -> CompletableFuture.supplyAsync(
                        () -> probeMirror(source, result)))
                .toList();
        List<UpdateMirror> probed = new ArrayList<>(sources.size());
        for (CompletableFuture<UpdateMirror> task : tasks) {
            probed.add(task.join());
        }
        return probed;
    }

    /**
     * 测一个下载源到实际安装包地址的延迟。
     *
     * <p>和参考项目一致，连续探测两次并取第二次：第一次包含 DNS/TLS 建连，
     * 第二次更接近实际下载时的延迟；第一次失败直接按不可用处理。
     */
    private UpdateMirror probeMirror(UpdateMirror source, UpdateCheckResult result) {
        String target = null;
        try {
            target = resolveTarget(source, result);
        } catch (Exception e) {
            // 地址缺失或格式错误：该源直接按不可用展示
        }
        long latency = -1L;
        if (StringUtils.isNotBlank(target)) {
            for (int attempt = 0; attempt < 2; attempt++) {
                latency = probeTarget(target);
                if (latency < 0) {
                    break;
                }
            }
        }
        return UpdateMirror.builder()
                .label(source.getLabel())
                .url(source.getUrl())
                .direct(source.isDirect())
                .latencyMs(latency)
                .build();
    }

    /**
     * 把下载源解析成实际可请求的安装包地址。
     *
     * <p>直链源直接返回完整地址；前缀源只用于 GitHub，必须拼到 GitHub 安装包地址前，
     * 不能拼到 GitCode 地址前。
     */
    private String resolveTarget(UpdateMirror source, UpdateCheckResult result) {
        if (source.isDirect()) {
            String direct = StringUtils.defaultIfBlank(source.getUrl(),
                    result == null ? null : result.getAssetUrl());
            validateHttpUrl(direct);
            return direct;
        }
        String base = githubAssetUrl(result);
        if (StringUtils.isBlank(base)) {
            throw new IllegalStateException("当前版本缺少 GitHub 安装包地址，无法使用该镜像");
        }
        String prefix = source.getUrl().trim();
        validateHttpUrl(prefix);
        return prefix.endsWith("/") ? prefix + base : prefix + "/" + base;
    }

    private UpdateMirror directMirror(String label, String url) {
        return UpdateMirror.builder()
                .label(label)
                .url(url)
                .direct(true)
                .latencyMs(0L)
                .build();
    }

    /** GitHub Release 安装包直链；GitHub API 正常情况下 assetUrl 已经是它 */
    private String githubAssetUrl(UpdateCheckResult result) {
        if (result == null
                || StringUtils.isBlank(result.getLatestVersion())
                || StringUtils.isBlank(result.getAssetName())) {
            return null;
        }
        return Constants.RELEASES_URL + "/download/" + result.getLatestVersion()
                + "/" + result.getAssetName();
    }

    /** GitCode Release 安装包直链；GitCode 的单个发行版页面是 /releases/{tag} */
    private String gitCodeAssetUrl(UpdateCheckResult result) {
        if (result == null
                || StringUtils.isBlank(result.getLatestVersion())
                || StringUtils.isBlank(result.getAssetName())) {
            return null;
        }
        return Constants.GITCODE_RELEASES_URL + "/download/" + result.getLatestVersion()
                + "/" + result.getAssetName();
    }

    private static boolean isGitCodeUrl(String url) {
        return hostMatches(url, "gitcode.com");
    }

    private static boolean isGitHubUrl(String url) {
        return hostMatches(url, "github.com");
    }

    private static boolean hostMatches(String url, String domain) {
        if (StringUtils.isBlank(url)) {
            return false;
        }
        try {
            String host = URI.create(url).getHost();
            if (host == null) {
                return false;
            }
            host = host.toLowerCase(Locale.ROOT);
            return host.equals(domain) || host.endsWith("." + domain);
        } catch (Exception e) {
            return false;
        }
    }

    private static String mirrorLabel(String prefix) {
        try {
            String host = URI.create(prefix).getHost();
            return StringUtils.isBlank(host) ? prefix : host + " 镜像";
        } catch (Exception e) {
            return prefix;
        }
    }

    private static void validateHttpUrl(String url) {
        if (StringUtils.isBlank(url)) {
            throw new IllegalArgumentException("下载地址不能为空");
        }
        URI uri = URI.create(url);
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("下载地址只支持 HTTP/HTTPS");
        }
    }

    /**
     * 单次探测：先 HEAD，部分镜像不支持 HEAD 时退回 GET；GET 只拿响应头就关闭流，
     * 不会把几十 MB 安装包读进内存。
     *
     * @return 毫秒延迟；失败或超时返回 -1
     */
    private long probeTarget(String target) {
        long start = System.nanoTime();
        try {
            HttpClient client = isGitCodeUrl(target) ? directProbeHttpClient : probeHttpClient;
            HttpRequest head = HttpRequest.newBuilder(URI.create(target))
                    .timeout(MIRROR_PROBE_TIMEOUT)
                    .header("User-Agent", "L4D2ModTool")
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .build();
            boolean reachable = false;
            try {
                HttpResponse<Void> response = client.send(
                        head, HttpResponse.BodyHandlers.discarding());
                reachable = response.statusCode() < 400;
            } catch (java.net.http.HttpTimeoutException timeout) {
                // HEAD 已经超时，再发 GET 只会让用户多等一轮，直接按不可用处理
                return -1L;
            } catch (Exception ignored) {
                // HEAD 不被支持或直接失败：继续用 GET 探测
            }
            if (!reachable) {
                HttpRequest get = HttpRequest.newBuilder(URI.create(target))
                        .timeout(MIRROR_PROBE_TIMEOUT)
                        .header("User-Agent", "L4D2ModTool")
                        .GET()
                        .build();
                HttpResponse<InputStream> response = client.send(
                        get, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream body = response.body()) {
                    // 只需要响应头，立即关闭，避免下载整个安装包
                }
                if (response.statusCode() >= 400) {
                    return -1L;
                }
            }
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            return Math.max(1L, elapsedMs);
        } catch (Exception e) {
            return -1L;
        }
    }

    /**
     * 开始下载最近一次检查到的安装包。
     *
     * <p>已经在下载中时直接返回当前进度；没有安装包直链时返回失败进度，由前端提示去页面手动下载。
     *
     * @param mirror 下载源地址；空字符串表示自动选择当前主源
     * @return 初始进度快照
     * 副作用：创建 updates 目录、提交下载线程、广播进度事件
     */
    @Override
    public UpdateProgress startDownload(String mirror) {
        UpdateCheckResult result = current;
        if (result == null || StringUtils.isBlank(result.getAssetUrl())) {
            UpdateProgress failed = UpdateProgress.failed("当前版本没有可用的安装包，请前往 Release 页面手动下载");
            progress = failed;
            eventPublisher.publish(failed);
            return failed;
        }
        if (!downloading.compareAndSet(false, true)) {
            // 已有下载在跑：直接返回当前进度，前端继续用 SSE 更新
            return progress;
        }
        downloadCancelled.set(false);

        String sourceLabel = "自动选择";
        UpdateMirror selected = findMirror(mirror, result);
        if (selected != null && StringUtils.isNotBlank(selected.getLabel())) {
            sourceLabel = selected.getLabel();
        } else if (StringUtils.isNotBlank(mirror)) {
            sourceLabel = mirror;
        }

        String url;
        try {
            url = buildDownloadUrl(result, selected, mirror);
        } catch (Exception e) {
            downloading.set(false);
            UpdateProgress failed = UpdateProgress.failed("下载源无效：" + friendlyError(e));
            progress = failed;
            eventPublisher.publish(failed);
            return failed;
        }

        String fileName = safeFileName(result.getAssetName(), "l4d2-mod-tool-setup.exe");
        String version = result.getLatestVersion();
        long expectedSize = result.getAssetSize() == null ? 0L : result.getAssetSize();
        UpdateProgress initial = UpdateProgress.builder()
                .stage("downloading")
                .message("正在从 " + sourceLabel + " 下载安装包")
                .percent(0)
                .fileName(fileName)
                .version(version)
                .totalBytes(expectedSize)
                .build();
        progress = initial;
        eventPublisher.publish(initial);

        String finalSourceLabel = sourceLabel;
        Thread worker = new Thread(
                () -> runDownload(url, fileName, finalSourceLabel, version, expectedSize),
                "update-downloader");
        worker.setDaemon(true);
        worker.start();
        return initial;
    }

    /**
     * 从指定检查结果对应的下载源列表里找到前端选中的那一项。
     *
     * <p>找不到时按旧版「镜像前缀」处理，保证旧前端或手填前缀仍可用。
     */
    private UpdateMirror findMirror(String url, UpdateCheckResult result) {
        if (StringUtils.isBlank(url)) {
            return null;
        }
        for (UpdateMirror mirror : mirrors(result)) {
            if (url.equals(mirror.getUrl())) {
                return mirror;
            }
        }
        return null;
    }

    private String buildDownloadUrl(UpdateCheckResult result, UpdateMirror selected, String mirror) {
        if (selected != null) {
            if (selected.isDirect()) {
                validateHttpUrl(selected.getUrl());
                return selected.getUrl();
            }
            return joinPrefix(selected.getUrl(), githubAssetUrl(result));
        }
        if (StringUtils.isBlank(mirror)) {
            validateHttpUrl(result.getAssetUrl());
            return result.getAssetUrl();
        }
        // 检查结果刷新后，前端可能还拿着上一轮的完整直链；按直链处理，避免被当成前缀拼接
        if (isInstallerUrl(mirror)) {
            validateHttpUrl(mirror);
            if (!isGitCodeUrl(mirror) && !isGitHubUrl(mirror)) {
                throw new IllegalArgumentException("不支持的安装包直链域名");
            }
            return mirror;
        }
        // 兼容旧版前端/手填：非空且不在列表里的值仍按镜像前缀处理，只拼 GitHub 地址
        return joinPrefix(mirror, githubAssetUrl(result));
    }

    private static boolean isInstallerUrl(String url) {
        if (StringUtils.isBlank(url)) {
            return false;
        }
        try {
            String path = URI.create(url).getPath();
            if (path == null) {
                return false;
            }
            String lower = path.toLowerCase(Locale.ROOT);
            return lower.endsWith(".exe") || lower.endsWith(".msi");
        } catch (Exception e) {
            return false;
        }
    }

    private String joinPrefix(String prefix, String target) {
        validateHttpUrl(prefix);
        if (StringUtils.isBlank(target)) {
            throw new IllegalStateException("当前版本缺少 GitHub 安装包地址，无法使用该镜像");
        }
        String normalized = prefix.trim();
        return normalized.endsWith("/") ? normalized + target : normalized + "/" + target;
    }

    /** 只取文件名并限制为安装包后缀，避免清单/接口里的名字带路径穿越 */
    private static String safeFileName(String raw, String fallback) {
        String name = StringUtils.defaultIfBlank(raw, fallback).replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (StringUtils.isBlank(name) || ".".equals(name) || "..".equals(name)) {
            name = fallback;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".exe") && !lower.endsWith(".msi")) {
            name = fallback;
        }
        return name;
    }

    @Override
    public boolean cancelDownload() {
        if (!downloading.get()) {
            return false;
        }
        downloadCancelled.set(true);
        return true;
    }

    /**
     * 下载安装包到数据目录并逐块广播进度。
     *
     * @param url          安装包下载地址（可能是镜像拼接后的地址）
     * @param fileName     落盘文件名
     * @param sourceLabel  下载源展示名，用于进度和错误提示
     * @param version      本次下载对应的版本号（锁定检查结果，避免下载中刷新导致串版本）
     * @param expectedSize Release 声明的安装包字节数；0 表示未知，跳过大小的最终校验
     * 副作用：写磁盘与广播 SSE；异常统一转成 failed 进度，不向上抛
     */
    private void runDownload(String url, String fileName, String sourceLabel,
                             String version, long expectedSize) {
        Path target = DataDirs.updates().resolve(fileName);
        Path part = target.resolveSibling(fileName + ".part");
        try {
            Files.createDirectories(target.getParent());
            log.info("开始下载更新安装包，下载源={}", sourceLabel);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(DOWNLOAD_TIMEOUT)
                    .header("User-Agent", "L4D2ModTool")
                    .GET()
                    .build();
            HttpClient client = isGitCodeUrl(url) ? directHttpClient : httpClient;
            HttpResponse<InputStream> response =
                    client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                failDownload("下载安装包失败：" + sourceLabel + " 返回 HTTP " + response.statusCode());
                return;
            }
            long total = response.headers().firstValueAsLong("Content-Length").orElse(expectedSize);
            long downloaded = 0L;
            long lastBytes = 0L;
            long lastStamp = System.nanoTime();

            try (InputStream in = response.body();
                 OutputStream out = Files.newOutputStream(part,
                         StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                         StandardOpenOption.WRITE)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    if (downloadCancelled.get()) {
                        out.flush();
                        deleteQuietly(part);
                        UpdateProgress cancelled = UpdateProgress.builder()
                                .stage("idle")
                                .message("已取消下载")
                                .build();
                        progress = cancelled;
                        eventPublisher.publish(cancelled);
                        return;
                    }
                    out.write(buffer, 0, read);
                    downloaded += read;
                    long now = System.nanoTime();
                    if (now - lastStamp >= PROGRESS_INTERVAL_NANOS) {
                        double seconds = (now - lastStamp) / 1_000_000_000.0;
                        long speed = seconds > 0 ? Math.round((downloaded - lastBytes) / seconds) : 0L;
                        UpdateProgress snapshot = UpdateProgress.builder()
                                .stage("downloading")
                                .message("正在从 " + sourceLabel + " 下载安装包")
                                .percent(percent(downloaded, total))
                                .downloadedBytes(downloaded)
                                .totalBytes(total)
                                .speedBytesPerSec(speed)
                                .fileName(fileName)
                                .version(version)
                                .build();
                        progress = snapshot;
                        eventPublisher.publish(snapshot);
                        lastBytes = downloaded;
                        lastStamp = now;
                    }
                }
            }

            if (expectedSize > 0 && downloaded != expectedSize) {
                deleteQuietly(part);
                failDownload("安装包大小不一致（期望 " + expectedSize + " 字节，实际 "
                        + downloaded + " 字节），请更换下载源重试");
                return;
            }

            // 落盘完成：原子改名，避免留下半成品
            Files.move(part, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            UpdateProgress done = UpdateProgress.builder()
                    .stage("done")
                    .message("安装包已下载完成")
                    .percent(100)
                    .downloadedBytes(downloaded)
                    .totalBytes(downloaded)
                    .fileName(fileName)
                    .version(version)
                    .filePath(target.toAbsolutePath().toString())
                    .build();
            progress = done;
            eventPublisher.publish(done);
            log.info("更新安装包下载完成: {}", target);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            deleteQuietly(part);
            failDownload("下载被中断");
        } catch (Exception e) {
            deleteQuietly(part);
            failDownload("下载安装包失败（" + sourceLabel + "）：" + friendlyError(e));
        } finally {
            downloading.set(false);
            downloadCancelled.set(false);
        }
    }

    /** 记录并广播失败进度 */
    private void failDownload(String message) {
        UpdateProgress failed = UpdateProgress.failed(message);
        progress = failed;
        eventPublisher.publish(failed);
        log.warn(message);
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 清理失败不影响主流程
        }
    }

    /** 把底层异常转成用户能看懂的中文说明 */
    private static String friendlyError(Exception e) {
        if (e instanceof java.net.http.HttpTimeoutException) {
            return "下载超时，请检查网络后重试";
        }
        if (e instanceof java.net.UnknownHostException) {
            return "无法解析下载地址的域名，请检查网络或代理设置";
        }
        if (e instanceof java.net.ConnectException) {
            return "连接更新源失败，请检查网络或代理设置后重试";
        }
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static int percent(long downloaded, long total) {
        if (total <= 0) {
            return 0;
        }
        return (int) Math.min(100, downloaded * 100 / total);
    }

    /**
     * 检查更新：GitCode 国内优先，失败后回退 GitHub 直连与 ghproxy。
     *
     * <p>GitCode 与 GitHub 的 Release JSON 字段基本兼容：都用 tag_name / body / assets，
     * 但 GitCode 没有根级 html_url，发布时间字段是 created_at，这里统一做兜底。
     *
     * @return 完成或失败的结果，从不抛异常
     * 副作用：最多发起一次 GitCode 请求和三次 GitHub 请求
     */
    private UpdateCheckResult requestLatestRelease() {
        UpdateCheckResult gitcode = requestRelease(
                Constants.GITCODE_RELEASE_API_URL,
                directHttpClient,
                REQUEST_TIMEOUT,
                Constants.GITCODE_RELEASES_URL,
                "GitCode");
        if (gitcode.getState() == UpdateCheckStateEnum.OK) {
            log.info("通过 GitCode 检查更新成功，最新版本 {}", gitcode.getLatestVersion());
            return gitcode;
        }
        log.info("GitCode 检查更新失败，回退 GitHub：{}", gitcode.getMessage());

        UpdateCheckResult direct = requestRelease(
                Constants.RELEASE_API_URL,
                httpClient,
                REQUEST_TIMEOUT,
                Constants.RELEASES_URL,
                "GitHub");
        if (direct.getState() == UpdateCheckStateEnum.OK) {
            return direct;
        }
        for (String mirror : MIRROR_URLS.subList(0, Math.min(2, MIRROR_URLS.size()))) {
            UpdateCheckResult mirrored = requestRelease(
                    mirror + Constants.RELEASE_API_URL,
                    probeHttpClient,
                    MIRROR_PROBE_TIMEOUT,
                    Constants.RELEASES_URL,
                    "GitHub 镜像");
            if (mirrored.getState() == UpdateCheckStateEnum.OK) {
                log.info("通过镜像 {} 检查更新成功", mirror);
                return mirrored;
            }
        }
        return direct;
    }

    /**
     * 从指定 Releases API 地址读取并解析最新版本。
     *
     * @param apiUrl          API 地址（可能是镜像前缀拼接后的地址）
     * @param client          使用的 HttpClient
     * @param timeout         单次请求超时
     * @param releasePageBase Release 页面基址，接口没有 html_url 时用它拼页面地址
     * @param sourceName      下载源名称，用于错误提示
     * @return 完成或失败的结果，从不抛异常
     */
    private UpdateCheckResult requestRelease(String apiUrl,
                                             HttpClient client,
                                             Duration timeout,
                                             String releasePageBase,
                                             String sourceName) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiUrl))
                    .timeout(timeout)
                    .header("Accept", "application/json")
                    // GitHub 要求请求必须带 User-Agent，缺省会被 403；GitCode 也接受该头
                    .header("User-Agent", "L4D2ModTool")
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return UpdateCheckResult.error("更新接口返回 HTTP " + response.statusCode());
            }
            JsonNode node = objectMapper.readTree(response.body());
            String tag = node == null ? null : node.path("tag_name").asText(null);
            if (tag == null || tag.isBlank()) {
                return UpdateCheckResult.error("接口返回中缺少版本号");
            }
            String url = node.path("html_url").asText(null);
            if (StringUtils.isBlank(url)) {
                // GitCode 的 Release JSON 没有根级 html_url，按 /releases/{tag} 拼
                url = releasePageBase + "/" + tag;
            }
            String notes = node.path("body").asText(null);
            String publishedAt = node.path("published_at").asText(null);
            if (StringUtils.isBlank(publishedAt)) {
                // GitCode 使用 created_at
                publishedAt = node.path("created_at").asText(null);
            }

            JsonNode asset = pickInstallerAsset(node.path("assets"));
            String assetName = asset == null ? null : asset.path("name").asText(null);
            String assetUrl = asset == null ? null : asset.path("browser_download_url").asText(null);
            Long assetSize = asset == null || !asset.hasNonNull("size") ? null : asset.path("size").asLong();

            return UpdateCheckResult.ok(tag, url, assetName, assetUrl, assetSize, notes, publishedAt);
        } catch (InterruptedException e) {
            // 保留中断标记，交给上层线程池处理
            Thread.currentThread().interrupt();
            return UpdateCheckResult.error("请求被中断");
        } catch (java.net.http.HttpTimeoutException e) {
            return UpdateCheckResult.error("连接 " + sourceName + " 超时");
        } catch (Exception e) {
            return UpdateCheckResult.error(sourceName + " 网络不可达或响应异常");
        }
    }

    /**
     * 从 Release 资源里挑选安装包。
     *
     * <p>只认 Windows 安装包：优先 .exe，其次 .msi；同一类型取第一个，
     * 避免把源码包（zip/tar.gz）当成安装包下载。
     *
     * @param assets Release 的 assets 数组
     * @return 命中的资源节点；没有可用安装包时返回 null
     */
    private JsonNode pickInstallerAsset(JsonNode assets) {
        if (assets == null || !assets.isArray()) {
            return null;
        }
        JsonNode msi = null;
        for (Iterator<JsonNode> it = assets.elements(); it.hasNext(); ) {
            JsonNode asset = it.next();
            String name = asset.path("name").asText("").toLowerCase();
            if (name.endsWith(".exe")) {
                return asset;
            }
            if (msi == null && name.endsWith(".msi")) {
                msi = asset;
            }
        }
        return msi;
    }
}
