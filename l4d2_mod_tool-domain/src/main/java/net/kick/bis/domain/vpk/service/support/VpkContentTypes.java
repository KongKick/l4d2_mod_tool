package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：按 VPK 内部路径推断浏览器可用的 Content-Type。
 * 所属领域：vpk。
 * 边界：只做展示用 MIME 推断，不解析文件内容。
 */

import java.util.Locale;

/**
 * VPK 条目 MIME 推断。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkContentTypes {

    private VpkContentTypes() {
    }

    /**
     * @param path VPK 内部路径
     * @return 适合 HTTP 响应的 Content-Type；未知类型回退 application/octet-stream
     */
    public static String detect(String path) {
        String extension = VpkTextCodec.extension(path);
        return switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            case "wav" -> "audio/wav";
            case "mp3" -> "audio/mpeg";
            case "ogg" -> "audio/ogg";
            case "json" -> "application/json";
            case "txt", "cfg", "res", "vmt", "nut", "nuc", "vdf", "lst", "ini",
                    "xml", "lua", "js", "css", "html", "md", "bat", "script", "vcd",
                    "vscript", "yaml", "yml" ->
                    "text/plain; charset=utf-8";
            default -> "application/octet-stream";
        };
    }

    /** @return 是否为浏览器可直接展示的图片类型 */
    public static boolean isImage(String path) {
        String extension = VpkTextCodec.extension(path);
        return "jpg".equals(extension) || "jpeg".equals(extension)
                || "png".equals(extension) || "gif".equals(extension)
                || "bmp".equals(extension);
    }

    /** @return 是否为可直接进入文本编辑器的扩展名 */
    public static boolean isText(String path) {
        return VpkTextCodec.isTextPath(path);
    }

    /** @return 小写扩展名，供前端徽章或调试使用 */
    public static String extension(String path) {
        return VpkTextCodec.extension(path.toLowerCase(Locale.ROOT));
    }
}