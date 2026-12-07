package net.kick.bis.domain.update.service;

/*
 * 文件职责：版本检查实现：调用 GitHub REST API 读取最新 Release，并把结果缓存到内存。
 * 所属领域：update。
 * 关键依赖：java.net.http.HttpClient（连接 5 秒 / 请求 8 秒超时）、Jackson、Constants 中的接口地址。
 * 数据流：后端启动任务 → 子线程调 check() → 写 volatile 缓存 → trigger 层接口读取 current()。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.enums.UpdateCheckStateEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 版本检查实现。
 *
 * <p>GitHub 在部分网络环境下会长时间无响应，因此连接与请求都设置了较短超时：
 * 连接 5 秒、整体请求 8 秒。超时或网络异常不会抛出，而是转成 {@code error} 结果，
 * 前端据此保持安静（不误报、不误亮红点）。
 *
 * <p>生命周期：Spring 单例（@Service），内部持有可复用的 HttpClient。
 * 线程安全：{@code current} 为 volatile 引用，整体替换而不改写内部字段；
 * {@code checking} 用 CAS 保证同一时刻只有一次真实网络请求。
 *
 * <p>持有的可变状态：最近一次检查结果、是否正在检查。
 */
@Slf4j
@Service
public class UpdateService implements IUpdateService {

    /** 连接建立超时：GitHub 被墙时通常卡在 TCP 握手，5 秒足够判定不可达 */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** 单次请求超时：覆盖 DNS 解析、握手与响应读取全程 */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    @Autowired
    private ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** 最近一次检查结果；未检查过时为 pending */
    private volatile UpdateCheckResult current = UpdateCheckResult.pending();

    /** 防止并发重复请求：启动任务与用户手动触发可能撞在一起 */
    private final AtomicBoolean checking = new AtomicBoolean(false);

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

    /**
     * 请求 GitHub Releases API，解析 tag_name 与 html_url。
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
            return UpdateCheckResult.ok(tag, url);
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
}
