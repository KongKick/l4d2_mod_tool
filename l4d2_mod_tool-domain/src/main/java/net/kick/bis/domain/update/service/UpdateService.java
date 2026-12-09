package net.kick.bis.domain.update.service;

/*
 * 文件职责：版本检查与安装包下载实现：调用 GitHub REST API 读取最新 Release，并把结果与下载进度缓存到内存。
 * 所属领域：update。
 * 关键依赖：java.net.http.HttpClient（连接 5 秒 / 请求 8 秒超时）、Jackson、Constants 中的接口地址、
 *          DataDirs（安装包落地目录）、IUpdateEventPublisher（SSE 广播）。
 * 数据流：后端启动任务 → 子线程调 check() → 写 volatile 缓存 → trigger 层接口读取；
 *         前端点「下载更新」→ startDownload() → 下载线程写 <数据目录>/updates/<assetName> → 广播进度。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.update.adapter.port.IUpdateEventPublisher;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 版本检查与安装包下载实现。
 *
 * <p>GitHub 在部分网络环境下会长时间无响应，因此连接与请求都设置了较短超时：
 * 连接 5 秒、整体请求 8 秒。超时或网络异常不会抛出，而是转成 {@code error} 结果，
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

    /** 连接建立超时：GitHub 被墙时通常卡在 TCP 握手，5 秒足够判定不可达 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** 单次请求超时：覆盖 DNS 解析、握手与响应读取全程 */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    /** 安装包下载超时：文件可能有几十 MB，给足时间 */
    private static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(30);

    /** 进度节流：约 5 次/秒，避免刷爆 SSE */
    private static final long PROGRESS_INTERVAL_NANOS = 200_000_000L;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IUpdateEventPublisher eventPublisher;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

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

    /**
     * 开始下载最近一次检查到的安装包。
     *
     * <p>已经在下载中时直接返回当前进度；没有安装包直链时返回失败进度，由前端提示去页面手动下载。
     *
     * @return 初始进度快照
     * 副作用：创建 updates 目录、提交下载线程、广播进度事件
     */
    @Override
    public UpdateProgress startDownload() {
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

        String fileName = StringUtils.defaultIfBlank(result.getAssetName(), "l4d2-mod-tool-setup.exe");
        UpdateProgress initial = UpdateProgress.builder()
                .stage("downloading")
                .message("正在下载安装包")
                .percent(0)
                .fileName(fileName)
                .version(result.getLatestVersion())
                .totalBytes(result.getAssetSize() == null ? 0L : result.getAssetSize())
                .build();
        progress = initial;
        eventPublisher.publish(initial);

        String url = result.getAssetUrl();
        Thread worker = new Thread(() -> runDownload(url, fileName), "update-downloader");
        worker.setDaemon(true);
        worker.start();
        return initial;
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
     * @param url      安装包直链
     * @param fileName 落盘文件名
     * 副作用：写磁盘与广播 SSE；异常统一转成 failed 进度，不向上抛
     */
    private void runDownload(String url, String fileName) {
        Path target = DataDirs.updates().resolve(fileName);
        Path part = target.resolveSibling(fileName + ".part");
        try {
            Files.createDirectories(target.getParent());
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(DOWNLOAD_TIMEOUT)
                    .header("User-Agent", "L4D2ModTool")
                    .GET()
                    .build();
            HttpResponse<InputStream> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                failDownload("下载安装包失败：GitHub 返回 HTTP " + response.statusCode());
                return;
            }
            long total = response.headers().firstValueAsLong("Content-Length").orElse(0L);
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
                                .message("正在下载安装包")
                                .percent(percent(downloaded, total))
                                .downloadedBytes(downloaded)
                                .totalBytes(total)
                                .speedBytesPerSec(speed)
                                .fileName(fileName)
                                .version(current.getLatestVersion())
                                .build();
                        progress = snapshot;
                        eventPublisher.publish(snapshot);
                        lastBytes = downloaded;
                        lastStamp = now;
                    }
                }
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
                    .version(current.getLatestVersion())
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
            failDownload("下载安装包失败：" + friendlyError(e));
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
            return "连接 GitHub 失败，请检查网络后重试";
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
     * 请求 GitHub Releases API，解析 tag、页面地址、安装包与更新说明。
     *
     * <p>安装包优先取名字里带 setup.exe / .msi 的资源；都没有时返回 null，
     * 前端据此提示用户去 Release 页面手动下载。
     *
     * @return 完成或失败的结果，从不抛异常
     * 副作用：发起一次 HTTPS 请求
     */
    private UpdateCheckResult requestLatestRelease() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(Constants.RELEASE_API_URL))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/vnd.github+json")
                    // GitHub 要求请求必须带 User-Agent，缺省会被 403
                    .header("User-Agent", "L4D2ModTool")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return UpdateCheckResult.error("GitHub 返回 HTTP " + response.statusCode());
            }
            JsonNode node = objectMapper.readTree(response.body());
            String tag = node == null ? null : node.path("tag_name").asText(null);
            if (tag == null || tag.isBlank()) {
                return UpdateCheckResult.error("接口返回中缺少版本号");
            }
            String url = node.path("html_url").asText(Constants.RELEASES_URL);
            String notes = node.path("body").asText(null);
            String publishedAt = node.path("published_at").asText(null);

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
            return UpdateCheckResult.error("连接 GitHub 超时");
        } catch (Exception e) {
            return UpdateCheckResult.error("网络不可达或响应异常");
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
