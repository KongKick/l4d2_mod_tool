package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：把本地或远程预览图规范化为详情接口可返回的 data URL，并生成适合落盘的 JPEG 封面。
 * 所属领域：vpk（详情读取）与 workshop（下载后封面缓存）共用。
 * 关键依赖：JDK ImageIO（JPEG/PNG/GIF 解码）。
 * 数据流：图片字节 → 文件头识别 → 超过体积上限时缩放并转 JPEG → data URL 或 sidecar 文件。
 * 运行时差异：GraalVM native image 没有可用的 AWT/ImageIO，native 下只做文件头识别，
 *             不在后端解码转码；需要原图的场景由详情预览接口直接返回原始字节。
 */

import lombok.extern.slf4j.Slf4j;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

/**
 * 预览图编码工具。
 *
 * <p>详情接口直接返回 base64，原图过大会让响应体膨胀；本地工坊封面又可能来自
 * 被错误命名为 .jpg 的 GIF，或分辨率不高但文件极大的动图。这里统一在超过
 * {@link #MAX_DATA_URL_BYTES} 时按最长边 {@value #MAX_DIMENSION} 缩放并转成 JPEG，
 * 既保证浏览器能显示，也避免把几十 MB 的原图塞进 JSON。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * <p>线程安全：所有方法只使用局部变量，可并发调用。
 * <p>持有的可变状态：无。
 */
@Slf4j
public final class PreviewImageCodec {

    /** data URL 中图片字节上限；超过后缩放转 JPEG */
    public static final long MAX_DATA_URL_BYTES = 8L * 1024 * 1024;

    /** 允许读取的源图片上限，防止异常大文件直接占满内存 */
    public static final long MAX_SOURCE_BYTES = 64L * 1024 * 1024;

    /** 缩放后的最长边；工坊详情展示宽度只有几百像素，1600 已足够清晰 */
    private static final int MAX_DIMENSION = 1600;

    /**
     * 当前是否运行在 GraalVM native image 中。
     *
     * <p>native image 没有完整的 AWT/ImageIO 支持：一旦调用 {@code ImageIO.read}，
     * 会在 {@code Toolkit.getDefaultToolkit()} 的 JNI 查找处抛 {@code NoSuchMethodError}。
     * 因此 native 下只做「文件头识别 + 原图直接返回」，不再做缩放转码。
     */
    public static final boolean NATIVE_IMAGE =
            System.getProperty("org.graalvm.nativeimage.imagecode") != null;

    private PreviewImageCodec() {
    }

    /**
     * 图片字节转 data URL。
     *
     * @param data 图片原始字节
     * @return data URL；空数据、无法识别或转换失败时返回 null
     * 副作用：超过上限时在内存中解码、缩放并重新编码，不写文件
     */
    public static String toDataUrl(byte[] data) {
        if (data == null || data.length == 0) {
            return null;
        }
        String mime = detectMime(data);
        if (mime != null && data.length <= MAX_DATA_URL_BYTES) {
            return dataUrl(data, mime);
        }
        // native image 没有可用的 AWT/ImageIO：超大图不在后端转码，交给详情预览接口原样返回。
        if (NATIVE_IMAGE) {
            return null;
        }
        byte[] jpeg = toJpeg(data);
        return jpeg == null ? null : dataUrl(jpeg, "image/jpeg");
    }

    /**
     * 把图片规范化为可落盘的 JPEG 封面。
     *
     * <p>小体积 JPEG 原样返回；其余格式或超大图统一转成 JPEG。
     * 这样 sidecar 固定使用 .jpg，既能被现有伴随文件移动/导出逻辑识别，
     * 也不会出现 .jpg 里实际是 GIF、读取时被体积上限跳过的问题。
     *
     * @param data 图片原始字节
     * @return JPEG 字节；无法识别或转换失败时返回 null
     * 副作用：在内存中解码、缩放并重新编码，不写文件
     */
    public static byte[] toCacheJpeg(byte[] data) {
        if (data == null || data.length == 0) {
            return null;
        }
        String mime = detectMime(data);
        if (mime == null) {
            return null;
        }
        if ("image/jpeg".equals(mime) && data.length <= MAX_DATA_URL_BYTES) {
            return data;
        }
        // native 下不能把大图解码重编码；避免工坊封面缓存把 AWT 异常带进请求链路。
        if (NATIVE_IMAGE) {
            return null;
        }
        return toJpeg(data);
    }

    /**
     * 按文件头识别浏览器可直接展示的图片类型。
     *
     * @param data 图片字节
     * @return image/jpeg、image/png、image/gif；无法识别返回 null
     */
    public static String detectMime(byte[] data) {
        if (data == null || data.length < 4) {
            return null;
        }
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (data.length >= 8
                && (data[0] & 0xFF) == 0x89
                && data[1] == 'P' && data[2] == 'N' && data[3] == 'G'
                && data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A) {
            return "image/png";
        }
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8') {
            return "image/gif";
        }
        return null;
    }

    private static byte[] toJpeg(byte[] data) {
        for (int dimension : new int[]{MAX_DIMENSION, 1024, 640}) {
            byte[] encoded = encodeJpeg(data, dimension);
            if (encoded != null && encoded.length > 0 && encoded.length <= MAX_DATA_URL_BYTES) {
                return encoded;
            }
        }
        return null;
    }

    private static byte[] encodeJpeg(byte[] data, int maxDimension) {
        try (ByteArrayInputStream input = new ByteArrayInputStream(data)) {
            BufferedImage source = ImageIO.read(input);
            if (source == null || source.getWidth() <= 0 || source.getHeight() <= 0) {
                return null;
            }
            BufferedImage rgb = scaleToRgb(source, maxDimension);
            try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                return ImageIO.write(rgb, "jpg", output) ? output.toByteArray() : null;
            }
        } catch (Exception | LinkageError e) {
            // NoSuchMethodError / ExceptionInInitializerError 等属于 LinkageError，不是 Exception；
            // 捕获后让调用方继续走「不缩放」的兜底路径，避免整个详情接口 500。
            log.debug("预览图转 JPEG 失败: {}", e.toString());
            return null;
        }
    }

    private static BufferedImage scaleToRgb(BufferedImage source, int maxDimension) {
        int width = source.getWidth();
        int height = source.getHeight();
        double scale = Math.min(1.0, (double) maxDimension / Math.max(width, height));
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));

        BufferedImage rgb = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            // GIF/PNG 可能带透明通道，转 JPEG 前先铺白底，避免透明区域变黑
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, targetWidth, targetHeight);
            graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            graphics.dispose();
        }
        return rgb;
    }

    private static String dataUrl(byte[] data, String mime) {
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(data);
    }
}
