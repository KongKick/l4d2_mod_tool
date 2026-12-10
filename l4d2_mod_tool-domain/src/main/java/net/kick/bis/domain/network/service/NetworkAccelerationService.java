package net.kick.bis.domain.network.service;

/*
 * 文件职责：Steam CDN 优选 IP 的核心领域服务：候选池拉取、TCP 延迟探测、512KB 下载测速、
 *          结果缓存、设置持久化与按 URL 解析当前 IP。
 * 所属领域：network（Steam CDN 网络加速）。
 * 关键依赖：IConfigStore（app_config）、IHttpStreamClient（按指定 IP 发请求）、Jackson（解析 IP 池）、
 *          JDK HttpClient（只用于拉取 IP 池，不能走优选 IP，避免循环）。
 * 数据流：IP 池 / 内置兜底 → 延迟排序 → 前 5 个下载测速 → 最优 IP 缓存 → 图片代理与下载任务读取。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient.HttpStreamResponse;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationSettings;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationStatus;
import net.kick.bis.domain.network.model.valobj.NetworkIpOption;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.enums.NetworkAccelerationModeEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Steam CDN 优选 IP 服务。
 *
 * <p>生命周期：Spring 单例（@Service）。启动时读取 app_config；应用就绪后延迟 2 秒，
 * 自动模式触发一次优选，其他模式只刷新候选列表。
 *
 * <p>线程安全：enabled / mode / fixedIp / current / candidates / selecting / lastError 均为 volatile；
 * 优选任务在单线程池中串行执行，并用 generation 版本号丢弃设置变更后的过期结果。
 * 候选延迟探测使用 8 线程并行，测速按延迟前 5 名顺序执行，避免并发测速互相抢带宽。
 */
@Slf4j
@Service
public class NetworkAccelerationService implements INetworkAccelerationService {

    /** 主 IP 池：按 Steam CDN 域名返回带分类的候选列表 */
    private static final String IP_POOL_URL =
            "https://lytvpk-get-ips.laoyutang.cn/?domain=cdn.steamusercontent.com&format=entries";

    /** 备用 IP 池：主接口不可用时尝试 */
    private static final String IP_POOL_BACKUP_URL = "https://lytvpk-backup.laoyutang.cn/ips";

    /** 固定测速对象：L4D2 工坊里的公开 UGC 文件，Range 只取前 512KB */
    private static final String SPEED_TEST_URL =
            "https://cdn.steamusercontent.com/ugc/17422697157949525994/3CC3989B60E22BB34BB884740110BC9AE5A19675/";

    /** 备用测速对象：公开工坊预览图；主对象失效时仍能量到 CDN 吞吐 */
    private static final String SPEED_TEST_FALLBACK_URL =
            "https://images.steamusercontent.com/ugc/14666792998470644207/A24148CB13246BE23D602E0FC146B2F5C0E703FF/";

    /** Steam CDN 两个需要走优选 IP 的域名 */
    private static final Set<String> STEAM_CDN_HOSTS =
            Set.of(Constants.STEAM_CDN_HOST, Constants.STEAM_IMAGE_HOST);

    /** IP 池不可用时的兜底候选，来自原项目内置列表 */
    private static final List<NetworkIpOption> BUILTIN_IPS = List.of(
            builtin("23.59.72.59"),
            builtin("23.59.72.42"),
            builtin("23.206.175.162"),
            builtin("23.206.175.170"),
            builtin("23.55.51.221"),
            builtin("23.67.75.74")
    );

    /** 延迟探测并发数：14 个候选约 2 轮完成 */
    private static final int LATENCY_THREADS = 8;

    /** 进入下载测速的候选数量 */
    private static final int SPEED_TEST_TOP = 5;

    /** 512KB 正式测速的字节数 */
    private static final long SPEED_TEST_BYTES = 512 * 1024;

    /** 64KB 预热字节数，不计入速度 */
    private static final long WARMUP_BYTES = 64 * 1024;

    /** TCP 80 端口握手超时 */
    private static final int TCP_PROBE_TIMEOUT_MS = 1500;

    @Autowired
    private IConfigStore configStore;

    @Autowired
    private IHttpStreamClient httpStreamClient;

    @Autowired
    private INetworkProxyService networkProxyService;

    @Autowired
    private ObjectMapper objectMapper;

    /** IP 池请求必须直连，不能使用优选 IP，否则首次启动会形成循环依赖 */
    private final HttpClient ipPoolClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();

    private final ExecutorService latencyPool = Executors.newFixedThreadPool(
            LATENCY_THREADS, daemonFactory("network-ip-latency"));

    private final ExecutorService selectionPool = Executors.newSingleThreadExecutor(
            daemonFactory("network-ip-select"));

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            daemonFactory("network-ip-scheduler"));

    /** 设置每次变化都递增，后台任务完成时版本不一致则丢弃结果 */
    private final AtomicLong generation = new AtomicLong();

    private volatile boolean enabled;

    private volatile NetworkAccelerationModeEnum mode = NetworkAccelerationModeEnum.AUTO;

    private volatile String fixedIp;

    private volatile NetworkIpOption current;

    private volatile List<NetworkIpOption> candidates = BUILTIN_IPS;

    private volatile boolean selecting;

    private volatile String lastError;

    /**
     * 启动时读取持久化设置。
     * 副作用：读 app_config；读取失败时保留默认值并记日志，不阻塞应用启动。
     */
    @PostConstruct
    public void loadSettings() {
        try {
            Config config = configStore.get();
            enabled = Boolean.TRUE.equals(config.getWorkshopIpEnabled());
            mode = NetworkAccelerationModeEnum.fromValue(config.getWorkshopIpMode());
            fixedIp = normalizeIp(config.getWorkshopFixedIp());
            if (enabled && mode == NetworkAccelerationModeEnum.MANUAL && fixedIp != null) {
                current = manualOption(fixedIp);
            }
        } catch (Exception e) {
            log.warn("读取网络加速配置失败，使用默认值", e);
        }
    }

    /**
     * 应用就绪后延迟启动：自动模式开始优选，其他情况只刷新候选列表，避免设置页首次打开为空。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        scheduler.schedule(() -> {
            // 数据库初始化可能晚于本 Bean 的 @PostConstruct，就绪后再读一次，避免默认值覆盖持久化设置
            loadSettings();
            if (networkProxyService.settings().isEnabled()) {
                // 代理开启时目标域名由代理解析，优选 IP 不参与连接，也不再拉取 IP 池
                return;
            }
            if (enabled && mode == NetworkAccelerationModeEnum.AUTO) {
                // 设置页可能在延迟任务之前已经通过 status() 触发优选，避免重复重启
                if (!selecting && current == null && lastError == null) {
                    startSelection();
                }
            } else {
                refreshCandidatesQuietly();
            }
        }, 2, TimeUnit.SECONDS);
    }

    @Override
    public NetworkAccelerationStatus status() {
        // 启动后前端可能先于 2 秒延迟任务打开设置页；这里兜底触发一次，
        // 否则前端拿到 selecting=false、currentIp=null 后不会继续轮询，界面会一直停在“等待优选”。
        ensureAutoSelectionStarted();
        return NetworkAccelerationStatus.builder()
                .enabled(enabled)
                .mode(mode)
                .fixedIp(fixedIp)
                .currentIp(current == null ? null : current.getIp())
                .currentCategory(current == null ? null : current.getCategory())
                .selecting(selecting)
                .lastError(lastError)
                .candidates(List.copyOf(candidates))
                .build();
    }

    /** 自动模式尚未选出 IP 且没有正在跑的任务时，补一次优选任务 */
    private void ensureAutoSelectionStarted() {
        if (networkProxyService.settings().isEnabled()) {
            return;
        }
        if (enabled && mode == NetworkAccelerationModeEnum.AUTO
                && current == null && !selecting && lastError == null) {
            startSelection();
        }
    }

    @Override
    public NetworkAccelerationStatus save(NetworkAccelerationSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("网络加速配置不能为空");
        }
        boolean nextEnabled = settings.getEnabled() == null ? enabled : settings.getEnabled();
        NetworkAccelerationModeEnum nextMode = settings.getMode() == null ? mode : settings.getMode();
        String nextFixedIp = normalizeIp(settings.getFixedIp());

        if (nextFixedIp != null && !isValidIp(nextFixedIp)) {
            throw new IllegalArgumentException("IP 地址格式不正确：" + nextFixedIp);
        }
        if (nextEnabled && nextMode == NetworkAccelerationModeEnum.MANUAL && nextFixedIp == null) {
            throw new IllegalArgumentException("手动模式需要先选择或填写一个 IP");
        }

        boolean previousEnabled = enabled;
        NetworkAccelerationModeEnum previousMode = mode;
        String previousFixedIp = fixedIp;

        Config config = new Config();
        config.setWorkshopIpEnabled(nextEnabled);
        config.setWorkshopIpMode(nextMode.getValue());
        config.setWorkshopFixedIp(nextFixedIp == null ? "" : nextFixedIp);
        configStore.save(config);

        enabled = nextEnabled;
        mode = nextMode;
        fixedIp = nextFixedIp;
        // 任何设置变化都让正在跑的旧优选失效
        generation.incrementAndGet();

        if (networkProxyService.settings().isEnabled()) {
            selecting = false;
            lastError = null;
            return status();
        }
        if (!enabled) {
            selecting = false;
            lastError = null;
            return status();
        }
        if (mode == NetworkAccelerationModeEnum.MANUAL) {
            current = manualOption(fixedIp);
            selecting = false;
            lastError = null;
            return status();
        }

        boolean changed = !previousEnabled
                || previousMode != NetworkAccelerationModeEnum.AUTO
                || !Objects.equals(previousFixedIp, fixedIp)
                || current == null;
        if (changed) {
            startSelection();
        }
        return status();
    }

    @Override
    public NetworkAccelerationStatus refresh() {
        if (networkProxyService.settings().isEnabled()) {
            throw new IllegalStateException("代理开启时优选 IP 不生效");
        }
        if (!enabled) {
            throw new IllegalStateException("请先开启优选 IP 加速");
        }
        if (mode != NetworkAccelerationModeEnum.AUTO) {
            throw new IllegalStateException("手动模式不需要自动测速");
        }
        startSelection();
        return status();
    }

    @Override
    public String preferredIpFor(String url) {
        // 代理开启时由代理服务器解析目标域名，优选 IP 不再参与连接，避免“先连代理又改写目标 IP”的冲突
        if (networkProxyService.settings().isEnabled()
                || !enabled || current == null || StringUtils.isBlank(current.getIp())) {
            return null;
        }
        try {
            URI uri = URI.create(url);
            return isSteamCdnHost(uri.getHost()) ? current.getIp() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 启动一次后台优选；设置变化时旧任务会因 generation 不一致而放弃写回 */
    private void startSelection() {
        if (!enabled || mode != NetworkAccelerationModeEnum.AUTO) {
            return;
        }
        long taskGeneration = generation.incrementAndGet();
        selecting = true;
        lastError = null;
        selectionPool.submit(() -> runSelection(taskGeneration));
    }

    /**
     * 优选主流程：拉候选 → TCP 延迟排序 → 前 5 名下载测速 → 缓存最优 IP。
     *
     * @param taskGeneration 启动时的版本号，用于丢弃过期结果
     */
    private void runSelection(long taskGeneration) {
        try {
            List<NetworkIpOption> loaded = loadCandidates();
            if (taskGeneration != generation.get()) {
                return;
            }
            List<NetworkIpOption> reachable = probeLatencies(loaded);
            if (reachable.isEmpty()) {
                throw new IllegalStateException("候选 IP 均无法连接，请检查网络或关闭加速");
            }
            if (taskGeneration != generation.get()) {
                return;
            }
            candidates = List.copyOf(reachable);

            int top = Math.min(SPEED_TEST_TOP, reachable.size());
            List<NetworkIpOption> finalists = new ArrayList<>(reachable.subList(0, top));
            NetworkIpOption best = null;
            for (NetworkIpOption option : finalists) {
                Long speed = measureSpeed(option.getIp());
                option.setSpeedBytesPerSec(speed);
                if (speed != null && speed > 0
                        && (best == null || speed > best.getSpeedBytesPerSec())) {
                    best = option;
                }
            }
            if (taskGeneration != generation.get()) {
                return;
            }
            // 所有测速都失败时退回延迟最低的节点，至少保证工坊还能走直连 IP
            current = best == null ? finalists.get(0) : best;
            lastError = null;
            log.info("优选 IP 完成: {}/{}，延迟 {}ms，速度 {} B/s",
                    current.getCategory(), current.getIp(), current.getLatencyMs(),
                    current.getSpeedBytesPerSec());
        } catch (Exception e) {
            if (taskGeneration == generation.get()) {
                lastError = e.getMessage() == null ? "优选 IP 失败" : e.getMessage();
                log.warn("优选 IP 失败: {}", lastError, e);
            }
        } finally {
            if (taskGeneration == generation.get()) {
                selecting = false;
            }
        }
    }

    /**
     * 并行探测 TCP 80 端口握手延迟，失败节点直接剔除。
     *
     * @param options 候选 IP
     * @return 按延迟升序排列的可达节点
     */
    private List<NetworkIpOption> probeLatencies(List<NetworkIpOption> options) {
        List<CompletableFuture<NetworkIpOption>> futures = new ArrayList<>();
        for (NetworkIpOption option : options) {
            futures.add(CompletableFuture.supplyAsync(() -> {
                Integer latency = tcpLatency(option.getIp());
                if (latency == null) {
                    return null;
                }
                return NetworkIpOption.builder()
                        .ip(option.getIp())
                        .category(option.getCategory())
                        .latencyMs(latency)
                        .build();
            }, latencyPool));
        }
        List<NetworkIpOption> reachable = new ArrayList<>();
        for (CompletableFuture<NetworkIpOption> future : futures) {
            try {
                NetworkIpOption option = future.get(4, TimeUnit.SECONDS);
                if (option != null) {
                    reachable.add(option);
                }
            } catch (Exception e) {
                future.cancel(true);
            }
        }
        reachable.sort(Comparator.comparingInt(NetworkIpOption::getLatencyMs));
        return reachable;
    }

    /**
     * 测量单个 IP 的 TCP 握手延迟。
     *
     * @param ip 候选 IP
     * @return 毫秒；连接失败返回 null
     */
    private Integer tcpLatency(String ip) {
        try (Socket socket = new Socket()) {
            long start = System.nanoTime();
            socket.connect(new InetSocketAddress(ip, 80), TCP_PROBE_TIMEOUT_MS);
            return (int) Math.max(1, (System.nanoTime() - start) / 1_000_000);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 用固定 Steam CDN 测试对象测下载速度：64KB 预热后，Range 读取 512KB 计时。
     *
     * @param ip 候选 IP
     * @return 字节/秒；失败返回 null
     */
    private Long measureSpeed(String ip) {
        try {
            Long speed = measureSpeedAt(ip, SPEED_TEST_URL);
            if (speed != null) {
                return speed;
            }
            return measureSpeedAt(ip, SPEED_TEST_FALLBACK_URL);
        } finally {
            // 不关闭当前正在承载下载/图片的连接池；候选 IP 的临时池可以释放
            if (current == null || !ip.equals(current.getIp())) {
                httpStreamClient.release(ip);
            }
        }
    }

    /**
     * 对单个测速对象做 64KB 预热 + 512KB Range 测速。
     *
     * @param ip   候选 IP
     * @param testUrl 测速对象
     * @return 字节/秒；状态码非 2xx 或读取失败返回 null
     */
    private Long measureSpeedAt(String ip, String testUrl) {
        try {
            try (HttpStreamResponse warmup = httpStreamClient.get(
                    testUrl, ip, "bytes=0-" + (WARMUP_BYTES - 1), 12)) {
                if (!isSuccessful(warmup.statusCode())) {
                    return null;
                }
                drain(warmup.body(), WARMUP_BYTES);
            }

            long start = System.nanoTime();
            long bytes;
            try (HttpStreamResponse test = httpStreamClient.get(
                    testUrl, ip, "bytes=0-" + (SPEED_TEST_BYTES - 1), 12)) {
                if (!isSuccessful(test.statusCode())) {
                    return null;
                }
                bytes = drain(test.body(), SPEED_TEST_BYTES);
            }
            long elapsed = System.nanoTime() - start;
            if (bytes <= 0 || elapsed <= 0) {
                return null;
            }
            return Math.round(bytes * 1_000_000_000.0 / elapsed);
        } catch (Exception e) {
            log.debug("优选 IP 测速失败: {} {} ({})", ip, testUrl, e.getMessage());
            return null;
        }
    }

    /** 读取并丢弃指定字节数，用于预热与限速读取；返回实际读到的字节数 */
    private long drain(InputStream input, long limit) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int read;
        while (total < limit) {
            int max = (int) Math.min(buffer.length, limit - total);
            read = input.read(buffer, 0, max);
            if (read == -1) {
                break;
            }
            total += read;
        }
        return total;
    }

    /**
     * 拉取候选 IP：主接口 → 备用接口 → 内置兜底；任何一步拿到非空列表即返回。
     */
    private List<NetworkIpOption> loadCandidates() {
        for (String url : List.of(IP_POOL_URL, IP_POOL_BACKUP_URL)) {
            try {
                List<NetworkIpOption> options = fetchIpPool(url);
                if (!options.isEmpty()) {
                    return options;
                }
            } catch (Exception e) {
                log.warn("拉取 IP 池失败: {} ({})", url, e.getMessage());
            }
        }
        return builtinOptions();
    }

    /**
     * 请求一个 IP 池地址并解析为候选列表。
     *
     * @param url IP 池地址
     * @return 去重后的候选；格式不合法时返回空列表
     */
    private List<NetworkIpOption> fetchIpPool(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(12))
                .header("User-Agent", "L4D2ModTool")
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = ipPoolClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("IP 池请求被中断");
        }
        if (response.statusCode() != 200) {
            throw new IllegalStateException("IP 池返回 HTTP " + response.statusCode());
        }
        JsonNode root = objectMapper.readTree(response.body());
        if (root == null || !root.isArray()) {
            throw new IllegalStateException("IP 池返回格式不是数组");
        }
        Map<String, NetworkIpOption> deduped = new LinkedHashMap<>();
        for (JsonNode node : root) {
            String ip = node.path("ip").asText("");
            String category = node.path("category").asText("Steam CDN");
            if (!isValidIp(ip) || deduped.containsKey(ip)) {
                continue;
            }
            deduped.put(ip, NetworkIpOption.builder().ip(ip).category(category).build());
            if (deduped.size() >= 30) {
                break;
            }
        }
        return new ArrayList<>(deduped.values());
    }

    /** 后台刷新候选列表，不改 current；自动优选进行中时跳过 */
    private void refreshCandidatesQuietly() {
        selectionPool.submit(() -> {
            if (selecting) {
                return;
            }
            try {
                List<NetworkIpOption> loaded = loadCandidates();
                if (!selecting && !loaded.isEmpty()) {
                    candidates = List.copyOf(loaded);
                }
            } catch (Exception e) {
                log.warn("刷新候选 IP 失败: {}", e.getMessage());
            }
        });
    }

    /** 内置兜底候选，每次返回新对象，避免测速结果污染静态列表 */
    private List<NetworkIpOption> builtinOptions() {
        List<NetworkIpOption> options = new ArrayList<>(BUILTIN_IPS.size());
        for (NetworkIpOption option : BUILTIN_IPS) {
            options.add(NetworkIpOption.builder()
                    .ip(option.getIp())
                    .category(option.getCategory())
                    .build());
        }
        return options;
    }

    /** 构造内置候选 */
    private static NetworkIpOption builtin(String ip) {
        return NetworkIpOption.builder().ip(ip).category("内置备用").build();
    }

    /** 手动指定 IP 的展示对象 */
    private NetworkIpOption manualOption(String ip) {
        return NetworkIpOption.builder().ip(ip).category("手动指定").build();
    }

    /** 去空白；空串转为 null，兼容用户在输入框里留空格 */
    private String normalizeIp(String ip) {
        if (ip == null) {
            return null;
        }
        String value = ip.trim();
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return value.isEmpty() ? null : value;
    }

    /**
     * 只接受 IPv4 / IPv6 字面量，避免把域名误当 IP 去解析。
     */
    private boolean isValidIp(String ip) {
        if (StringUtils.isBlank(ip) || !ip.matches("[0-9a-fA-F:.]+")) {
            return false;
        }
        try {
            InetAddress.getByName(ip);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 是否为需要走优选 IP 的 Steam CDN 域名 */
    private boolean isSteamCdnHost(String host) {
        return host != null && STEAM_CDN_HOSTS.contains(host.toLowerCase());
    }

    private boolean isSuccessful(int statusCode) {
        return statusCode >= 200 && statusCode < 300;
    }

    /** 守护线程工厂：优选任务不能阻止应用退出 */
    private static ThreadFactory daemonFactory(String prefix) {
        AtomicInteger sequence = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + sequence.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
        selectionPool.shutdownNow();
        latencyPool.shutdownNow();
    }
}
