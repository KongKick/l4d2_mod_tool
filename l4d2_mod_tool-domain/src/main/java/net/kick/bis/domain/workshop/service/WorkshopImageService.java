package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊图片代理的领域实现：校验图片域名，Steam 图片按当前优选 IP 拉取，
 *          ZHR 图片走直连透明转发（带 ZHR Referer，不套 Steam 优选 IP）。
 * 所属领域：workshop。
 * 关键依赖：INetworkAccelerationService（Steam 优选 IP）、IHttpStreamClient（Steam 流式 HTTP）、
 *          JDK HttpClient（ZHR 直连转发）。
 * 数据流：图片 URL → 域名/协议校验 → 按来源选择抓取方式 → byte[] + Content-Type。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient.HttpStreamResponse;
import net.kick.bis.domain.network.service.INetworkAccelerationService;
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
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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

    /** ZHR 直连客户端：不经过 Steam CDN 的优选 IP 连接池 */
    private final HttpClient zhrHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();

    @Override
    public WorkshopImage load(String url) {
        URI uri = validate(url);
        if (isZhrImageHost(uri.getHost())) {
            return loadZhrDirect(url);
        }

        String preferredIp = networkAccelerationService.preferredIpFor(url);
        if (preferredIp != null) {
            try {
                return loadOnce(url, preferredIp);
            } catch (Exception e) {
                // 优选 IP 对应的边缘节点不可用/不服务图片时，直接回退系统 DNS，避免整页缩略图全裂
                log.warn("优选 IP 加载图片失败，回退直连: {} ({})", url, e.getMessage());
            }
        }
        try {
            return loadOnce(url, null);
        } catch (AppException e) {
            throw e;
        } catch (IOException e) {
            log.warn("工坊图片加载失败: {} ({})", url, e.getMessage());
            throw new AppException(ResponseCode.IO_ERROR, "图片加载失败：" + e.getMessage());
        }
    }

    /**
     * 按指定 IP（可为空）读取一次 Steam 图片。
     *
     * @param url         已校验的 Steam 图片地址
     * @param preferredIp 优选 IP；null 表示系统 DNS 直连
     * @return 图片二进制与类型
     * @throws IOException 网络读取失败
     */
    private WorkshopImage loadOnce(String url, String preferredIp) throws IOException {
        try (HttpStreamResponse response = httpStreamClient.get(url, preferredIp, null, 30)) {
            if (response.statusCode() != 200) {
                throw new AppException(ResponseCode.IO_ERROR,
                        "图片加载失败：Steam 返回 HTTP " + response.statusCode());
            }
            if (response.contentLength() > MAX_IMAGE_BYTES) {
                throw new AppException(ResponseCode.IO_ERROR, "图片超过 12MB，已拒绝加载");
            }
            byte[] data = readLimited(response.body());
            return toWorkshopImage(url, data, response.contentType());
        }
    }

    /**
     * ZHR 图片直连转发：补 Referer 和浏览器 UA，不使用优选 IP。
     *
     * @param url 已校验的 ZHR 加速器地址
     * @return 图片二进制与类型
     */
    private WorkshopImage loadZhrDirect(String url) {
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
                if (contentLength > MAX_IMAGE_BYTES) {
                    throw new AppException(ResponseCode.IO_ERROR, "图片超过 12MB，已拒绝加载");
                }
                byte[] data = readLimited(body);
                String contentType = response.headers().firstValue("Content-Type").orElse(null);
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
        if (data.length >= 6
                && data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8'
                && (data[4] == '7' || data[4] == '9') && data[5] == 'a') {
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

    /** 读取响应体并做硬上限保护；超过上限立即中止 */
    private byte[] readLimited(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        long total = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > MAX_IMAGE_BYTES) {
                throw new AppException(ResponseCode.IO_ERROR, "图片超过 12MB，已拒绝加载");
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private boolean isZhrImageHost(String host) {
        return host != null && ZHR_IMAGE_HOSTS.contains(host.toLowerCase(Locale.ROOT));
    }
}
