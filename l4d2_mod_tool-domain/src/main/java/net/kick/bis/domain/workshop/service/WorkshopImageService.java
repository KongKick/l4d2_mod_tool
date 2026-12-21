package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊图片代理的领域实现：校验图片域名，Steam 图片按当前优选 IP 拉取，
 *          ZHR 图片走直连透明转发（带 ZHR Referer，不套 Steam 优选 IP）。
 * 所属领域：workshop。
 * 关键依赖：INetworkAccelerationService（Steam 优选 IP）、IHttpStreamClient（Steam 流式 HTTP）、
 *          JDK HttpClient（ZHR 直连转发）。
 * 数据流：图片 URL → 域名/协议校验 → 按来源选择抓取方式 → byte[] + Content-Type。
 */

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient.HttpStreamResponse;
import net.kick.bis.domain.network.service.INetworkAccelerationService;
import net.kick.bis.domain.network.service.INetworkProxyService;
import net.kick.bis.domain.workshop.model.valobj.WorkshopImage;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

/**
 * 工坊图片代理：Steam 图片允许优选 IP，ZHR 图片只做带 Referer 的透明转发。
 *
 * <p>ZHR 的 accelerator 节点对没有 Referer 的请求直接返回 403；Tauri 的 img 请求不会带
 * zhrradiant.com 的 Referer，因此必须由本地后端代取。该路径不读取优选 IP，也不改写目标地址，
 * 只是补上来源站要求的请求头后直连。
 *
 * <p>生命周期：Spring 单例（@Service），无本地缓存；浏览器按响应头缓存 1 小时。
 * 线程安全：无状态，可并发读取。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class WorkshopImageService implements IWorkshopImageService {

    /** 单张图片上限：Steam 工坊大图通常远小于该值，防止异常响应占满内存 */
    private static final long MAX_IMAGE_BYTES = 12L * 1024 * 1024;

    /**
     * 动图 GIF 封面的单独上限。
     *
     * <p>部分作者把多帧 GIF 直接当封面：512×512 约 16MB、1080×1080 约 24MB，原图就超过
     * {@link #MAX_IMAGE_BYTES}；而 Steam CDN 的 imw/imh 缩放对 GIF 基本无效——要么缩小后
     * 仍远超上限，要么处理卡住不返回。因此文件头确认为 GIF 时放宽到 32MB，
     * 其余格式仍按 12MB 限制。
     */
    private static final long MAX_GIF_BYTES = 32L * 1024 * 1024;

    /** GIF 文件头探测字节数："GIF87a" / "GIF89a" */
    private static final int GIF_HEADER_PROBE_BYTES = 6;

    /**
     * 详情预览图请求的 CDN 缩放参数。
     *
     * <p>部分作者上传 7200×7200 PNG 作为封面，原图可达 20MB+，直接下载会触发
     * {@link #MAX_IMAGE_BYTES} 上限；Steam 图片 CDN 支持 imw/imh 参数，先要 1600px
     * 缩略图即可，既够详情展示，也避免解码大图占内存。
     */
    private static final String STEAM_IMAGE_RESIZE_QUERY =
            "imw=1600&imh=1600&ima=fit&impolicy=Letterbox";

    /** 下载后封面缓存允许读取的上限：原图可能很大，交给 PreviewImageCodec 缩放后再落盘 */
    private static final long MAX_CACHE_IMAGE_BYTES = 64L * 1024 * 1024;

    /** ZHR 图片加速器要求的来源页；不带这个头会 403 */
    private static final String ZHR_IMAGE_REFERER = "https://zhrradiant.com/tools/l4d2-workshop/";

    /** 与浏览器一致的 UA，避免 ZHR 加速器对非浏览器 UA 做额外限制 */
    private static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    /** ZHR 的图片加速节点；这些地址已经是加速后的地址，只做直连转发 */
    private static final Set<String> ZHR_IMAGE_HOSTS = Set.of(
            Constants.ZHR_IMAGE_ACCELERATOR_HOST,
            Constants.ZHR_IMAGE_ACCELERATOR_LA_HOST);

    /** 允许代理的图片域名：Steam 原始图片 + ZHR 加速器 */
    private static final Set<String> ALLOWED_HOSTS = Set.of(
            Constants.STEAM_CDN_HOST,
            Constants.STEAM_IMAGE_HOST,
            Constants.ZHR_IMAGE_ACCELERATOR_HOST,
            Constants.ZHR_IMAGE_ACCELERATOR_LA_HOST);

    @Autowired
    private INetworkAccelerationService networkAccelerationService;

    @Autowired
    private IHttpStreamClient httpStreamClient;

    @Autowired
    private INetworkProxyService networkProxyService;

    /** ZHR 直连客户端：不经过 Steam CDN 的优选 IP 连接池，但仍受全局代理控制 */
    private HttpClient zhrHttpClient;

    /**
     * 创建 ZHR 图片客户端；代理选择器动态读取当前设置。
     * 副作用：创建 JDK HttpClient 实例。
     */
    @PostConstruct
    public void initHttpClient() {
        zhrHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.ALWAYS)
                .proxy(networkProxyService.proxySelector())
                .build();
    }

    @Override
    public WorkshopImage load(String url) {
        return load(url, MAX_IMAGE_BYTES);
    }

    @Override
    public WorkshopImage loadForCache(String url) {
        return load(url, MAX_CACHE_IMAGE_BYTES);
    }

    /**
     * 读取图片并按调用场景限制响应大小。
     *
     * @param url      图片地址
     * @param maxBytes 本次允许的最大图片字节数
     * @return 图片二进制与类型
     */
    private WorkshopImage load(String url, long maxBytes) {
        URI uri = validate(url);
        String resizedUrl = resizeSteamPreviewUrl(url, uri);
        boolean hasResized = !resizedUrl.equals(url);
        if (isZhrImageHost(uri.getHost())) {
            try {
                // 一律先取原图：GIF 动图经 CDN 缩放后可能反而膨胀甚至超时，只有原图超限才尝试缩放图
                return loadZhrDirect(url, maxBytes);
            } catch (ImageTooLargeException e) {
                if (hasResized && !e.isGif()) {
                    log.warn("ZHR 原始预览图超过大小上限，改用 CDN 缩放图: {}", url);
                    return loadZhrDirect(resizedUrl, maxBytes);
                }
                throw e;
            }
        }
        try {
            return loadSteamUrl(url, maxBytes, url);
        } catch (ImageTooLargeException e) {
            // GIF 已按动图上限放宽仍超限时，CDN 缩放同样缩不小，直接报错避免再等一次超时
            if (hasResized && !e.isGif()) {
                log.warn("Steam 原始预览图超过大小上限，改用 CDN 缩放图: {}", url);
                return loadSteamUrl(resizedUrl, maxBytes, url);
            }
            throw e;
        }
    }

    /**
     * 读取一次 Steam 图片：先按当前优选 IP 尝试，失败后回退系统 DNS 直连。
     *
     * @param requestUrl  实际请求地址（原始地址，或原图超限时改用的缩放地址）
     * @param maxBytes    本次允许的最大图片字节数
     * @param originalUrl 原始图片地址，仅用于日志
     * @return 图片二进制与类型
     */
    private WorkshopImage loadSteamUrl(String requestUrl, long maxBytes, String originalUrl) {
        String preferredIp = networkAccelerationService.preferredIpFor(requestUrl);
        if (preferredIp != null) {
            try {
                return loadOnce(requestUrl, preferredIp, maxBytes, originalUrl);
            } catch (AppException e) {
                // 大小超限属于明确结果，直接交给上层决定是否改用缩放图，不必再直连重试
                throw e;
            } catch (Exception e) {
                // 优选 IP 对应的边缘节点不可用/不服务图片时，直接回退系统 DNS，避免整页缩略图全裂
                log.warn("优选 IP 加载图片失败，回退直连: {} ({})", originalUrl, e.getMessage());
            }
        }
        try {
            return loadOnce(requestUrl, null, maxBytes, originalUrl);
        } catch (AppException e) {
            throw e;
        } catch (IOException e) {
            log.warn("工坊图片加载失败: {} ({})", originalUrl, e.getMessage());
            throw new AppException(ResponseCode.IO_ERROR, "图片加载失败：" + e.getMessage());
        }
    }

    /**
     * 按指定 IP（可为空）读取一次 Steam 图片。
     *
     * @param requestUrl  实际请求地址；可能已追加 CDN 缩放参数
     * @param preferredIp 优选 IP；null 表示系统 DNS 直连
     * @param maxBytes    本次允许的最大图片字节数（GIF 动图会按 {@link #MAX_GIF_BYTES} 放宽）
     * @param originalUrl 原始地址，仅用于日志
     * @return 图片二进制与类型
     * @throws IOException 网络读取失败
     */
    private WorkshopImage loadOnce(String requestUrl, String preferredIp, long maxBytes,
                                   String originalUrl) throws IOException {
        try (HttpStreamResponse response = httpStreamClient.get(requestUrl, preferredIp, null, 30)) {
            if (response.statusCode() != 200) {
                throw new AppException(ResponseCode.IO_ERROR,
                        "图片加载失败：Steam 返回 HTTP " + response.statusCode());
            }
            if (response.contentLength() > gifLimit(maxBytes)) {
                // 体积大到连动图放宽上限也装不下：先嗅探文件头区分 GIF / 普通图片，再决定错误类型
                throw tooLargeByHeader(response.body(), response.contentLength(), maxBytes,
                        response.contentType());
            }
            byte[] data = readLimited(response.body(), maxBytes);
            return toWorkshopImage(originalUrl, data, response.contentType());
        }
    }

    /**
     * ZHR 图片直连转发：补 Referer 和浏览器 UA，不使用优选 IP。
     *
     * @param url 已校验的 ZHR 加速器地址
     * @param maxBytes 本次允许的最大图片字节数
     * @return 图片二进制与类型
     */
    private WorkshopImage loadZhrDirect(String url, long maxBytes) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Referer", ZHR_IMAGE_REFERER)
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .header("Accept-Encoding", "identity")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = zhrHttpClient.send(
                    request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new AppException(ResponseCode.IO_ERROR,
                            "图片加载失败：ZHR 返回 HTTP " + response.statusCode());
                }
                long contentLength = response.headers().firstValueAsLong("Content-Length").orElse(0);
                String contentType = response.headers().firstValue("Content-Type").orElse(null);
                if (contentLength > gifLimit(maxBytes)) {
                    throw tooLargeByHeader(body, contentLength, maxBytes, contentType);
                }
                byte[] data = readLimited(body, maxBytes);
                return toWorkshopImage(url, data, contentType);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ResponseCode.IO_ERROR, "图片加载被中断");
        } catch (AppException e) {
            throw e;
        } catch (IOException e) {
            log.warn("ZHR 图片加载失败: {} ({})", url, e.getMessage());
            throw new AppException(ResponseCode.IO_ERROR, "图片加载失败：" + e.getMessage());
        }
    }

    /**
     * 给 Steam 预览图追加 CDN 缩放参数；ZHR 加速器包裹的地址需要改内层 url 参数。
     *
     * <p>只处理 images.steamusercontent.com 的预览图，不动 cdn.steamusercontent.com
     * 的文件下载地址，也不重复追加已有缩放参数。
     *
     * @param url 原始图片地址
     * @param uri 已校验的外层 URI
     * @return 实际请求地址；无需调整时原样返回
     */
    private String resizeSteamPreviewUrl(String url, URI uri) {
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (Constants.STEAM_IMAGE_HOST.equals(host)) {
            return appendSteamResizeQuery(url);
        }
        if (!isZhrImageHost(host)) {
            return url;
        }

        String rawQuery = uri.getRawQuery();
        if (StringUtils.isBlank(rawQuery)) {
            return url;
        }
        String[] parts = rawQuery.split("&");
        boolean changed = false;
        for (int i = 0; i < parts.length; i++) {
            int separator = parts[i].indexOf('=');
            if (separator <= 0 || !"url".equals(parts[i].substring(0, separator))) {
                continue;
            }
            try {
                String inner = URLDecoder.decode(parts[i].substring(separator + 1), StandardCharsets.UTF_8);
                String resized = appendSteamResizeQuery(inner);
                if (!resized.equals(inner)) {
                    parts[i] = "url=" + URLEncoder.encode(resized, StandardCharsets.UTF_8);
                    changed = true;
                }
            } catch (IllegalArgumentException e) {
                log.debug("ZHR 图片地址解码失败: {}", url);
            }
        }
        if (!changed) {
            return url;
        }
        return uri.getScheme() + "://" + uri.getRawAuthority() + uri.getRawPath()
                + "?" + String.join("&", parts);
    }

    /** 仅对 Steam 预览图追加缩放参数，已有 imw 参数时保持原样 */
    private String appendSteamResizeQuery(String url) {
        if (StringUtils.isBlank(url)) {
            return url;
        }
        try {
            URI uri = URI.create(url);
            if (uri.getHost() == null
                    || !Constants.STEAM_IMAGE_HOST.equalsIgnoreCase(uri.getHost())
                    || (uri.getRawQuery() != null
                    && uri.getRawQuery().toLowerCase(Locale.ROOT).contains("imw="))) {
                return url;
            }
            return url + (url.contains("?") ? "&" : "?") + STEAM_IMAGE_RESIZE_QUERY;
        } catch (IllegalArgumentException e) {
            return url;
        }
    }

    /**
     * 校验图片地址：仅 https、无用户信息、端口为默认 443、域名在白名单内。
     *
     * @param url 前端传入的原始图片地址
     * @return 解析后的 URI
     * @throws IllegalArgumentException 地址为空或不符合约束
     */
    private URI validate(String url) {
        if (StringUtils.isBlank(url) || url.length() > 2048) {
            throw new IllegalArgumentException("图片地址为空或过长");
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception e) {
            throw new IllegalArgumentException("图片地址格式不正确");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("只支持 https 图片地址");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("图片地址不能包含用户信息");
        }
        int port = uri.getPort();
        if (port != -1 && port != 443) {
            throw new IllegalArgumentException("图片地址端口不合法");
        }
        String host = uri.getHost();
        if (host == null || !ALLOWED_HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("不支持的图片域名");
        }
        return uri;
    }

    /** 统一按文件头识别图片，避免上游把图片标成 application/octet-stream 时被误判 */
    private WorkshopImage toWorkshopImage(String url, byte[] data, String contentTypeHeader) {
        if (data.length == 0) {
            throw new AppException(ResponseCode.IO_ERROR, "图片加载失败：响应为空");
        }
        String detected = detectImageType(data);
        if (detected == null) {
            log.warn("工坊图片不是可识别的图片格式: {}（Content-Type={}，{} 字节）",
                    url, contentTypeHeader, data.length);
            throw new AppException(ResponseCode.IO_ERROR, "图片加载失败：响应不是图片");
        }
        String contentType = normalizeContentType(contentTypeHeader);
        return WorkshopImage.builder()
                .data(data)
                .contentType(contentType == null ? detected : contentType)
                .build();
    }

    /** 只接受 image/*；缺 Content-Type 或非图片时返回 null，由文件头兜底 */
    private String normalizeContentType(String contentType) {
        if (StringUtils.isBlank(contentType)) {
            return null;
        }
        String lower = contentType.toLowerCase(Locale.ROOT);
        return lower.startsWith("image/") ? contentType : null;
    }

    /**
     * 根据文件头识别图片格式，避免 CDN 把图片标成 octet-stream 时被误判。
     *
     * @param data 响应二进制
     * @return 可用的 image/* MIME；无法识别返回 null
     */
    private String detectImageType(byte[] data) {
        if (data.length >= 3
                && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (data.length >= 8
                && (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G'
                && data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A) {
            return "image/png";
        }
        if (isGifHeader(data)) {
            return "image/gif";
        }
        if (data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return "image/webp";
        }
        if (data.length >= 2 && data[0] == 'B' && data[1] == 'M') {
            return "image/bmp";
        }
        if (data.length >= 12
                && data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p') {
            String brand = new String(data, 8, 4, java.nio.charset.StandardCharsets.US_ASCII);
            if ("avif".equals(brand) || "avis".equals(brand)) {
                return "image/avif";
            }
            if ("heic".equals(brand) || "heix".equals(brand)
                    || "heif".equals(brand) || "mif1".equals(brand)) {
                return "image/heic";
            }
        }
        int offset = 0;
        while (offset < data.length && offset < 16
                && (data[offset] == ' ' || data[offset] == '\n'
                || data[offset] == '\r' || data[offset] == '\t')) {
            offset++;
        }
        if (offset < data.length) {
            String head = new String(data, offset, Math.min(64, data.length - offset),
                    java.nio.charset.StandardCharsets.UTF_8);
            if (head.startsWith("<svg") || head.startsWith("<?xml")) {
                return "image/svg+xml";
            }
        }
        return null;
    }

    /**
     * 读取响应体并做硬上限保护；超过上限立即中止。
     *
     * <p>先探测前 6 个字节的文件头：GIF 动图封面放宽到 {@link #MAX_GIF_BYTES}，
     * 其余格式仍按 maxBytes 限制。
     *
     * @param input    响应流
     * @param maxBytes 普通图片允许的最大字节数
     * @return 完整图片字节
     * @throws IOException 读取失败或超过上限
     */
    private byte[] readLimited(InputStream input, long maxBytes) throws IOException {
        byte[] head = input.readNBytes(GIF_HEADER_PROBE_BYTES);
        boolean gif = isGifHeader(head);
        long limit = gif ? gifLimit(maxBytes) : maxBytes;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(head, 0, head.length);
        long total = head.length;
        byte[] buffer = new byte[16 * 1024];
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw tooLarge(limit, gif);
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    /**
     * 响应头 Content-Length 已超过硬上限时的快速拒绝：先嗅探前几个字节确认是否 GIF，
     * 再决定按动图上限还是普通上限报错（原始 GIF 的 Content-Type 常为 octet-stream）。
     * 调用方会立即抛错，因此嗅探消费掉的 6 个字节无需回填。
     */
    private ImageTooLargeException tooLargeByHeader(InputStream body, long contentLength, long maxBytes,
                                                    String contentType) throws IOException {
        byte[] head = body.readNBytes(GIF_HEADER_PROBE_BYTES);
        boolean gif = isGifHeader(head) || isGifContentType(contentType);
        return gif ? tooLarge(gifLimit(maxBytes), true) : tooLarge(maxBytes, false);
    }

    /** GIF 实际允许的最大字节数：普通代理入口 12MB 放宽到 32MB，封面缓存入口保持更大的 64MB */
    private long gifLimit(long maxBytes) {
        return Math.max(maxBytes, MAX_GIF_BYTES);
    }

    /** 按文件头判断是否为 GIF（GIF87a / GIF89a） */
    private boolean isGifHeader(byte[] data) {
        return data.length >= GIF_HEADER_PROBE_BYTES
                && data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8'
                && (data[4] == '7' || data[4] == '9') && data[5] == 'a';
    }

    /** 按 Content-Type 粗判是否为 GIF：仅用于响应头超过硬上限时决定是否值得回退缩放图 */
    private boolean isGifContentType(String contentType) {
        return contentType != null && contentType.toLowerCase(Locale.ROOT).contains("gif");
    }

    /** 统一的图片超限异常文案；缓存入口允许更大，提示按实际上限生成 */
    private ImageTooLargeException tooLarge(long maxBytes, boolean gif) {
        return new ImageTooLargeException(
                "图片超过 " + (maxBytes / 1024 / 1024) + "MB，已拒绝加载", gif);
    }

    /** 图片超过体积上限；gif 标记告诉调用方“改用 CDN 缩放图”对动图无效 */
    private static final class ImageTooLargeException extends AppException {

        private static final long serialVersionUID = 1L;

        private final boolean gif;

        private ImageTooLargeException(String message, boolean gif) {
            super(ResponseCode.IO_ERROR, message);
            this.gif = gif;
        }

        private boolean isGif() {
            return gif;
        }
    }

    private boolean isZhrImageHost(String host) {
        return host != null && ZHR_IMAGE_HOSTS.contains(host.toLowerCase(Locale.ROOT));
    }
}
