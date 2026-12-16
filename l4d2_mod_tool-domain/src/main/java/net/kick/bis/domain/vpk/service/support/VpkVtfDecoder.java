package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：解析 VPK 内 .vtf 贴图并解码最高分辨率 mipmap 为 PNG 字节。
 * 所属领域：vpk。
 * 关键依赖：仅 JDK 标准库（ByteBuffer / Deflater / CRC32），不依赖 AWT/ImageIO，保证 GraalVM native 可用。
 * 边界：只用于只读预览，不写盘、不修改 VPK；无法解码的格式返回元信息与原因，不抛异常中断预览。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Valve Texture Format（VTF 7.x）只读解码头与像素解码器。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkVtfDecoder {

    private static final int MAX_PIXELS = 8192 * 8192;

    private VpkVtfDecoder() {
    }

    /**
     * 解析 VTF 并解码最高分辨率 mipmap 为 PNG。
     *
     * @param path VPK 内部路径
     * @param data VTF 完整字节
     * @return 元信息与 PNG；格式不支持或文件损坏时 decodable=false 并给出原因
     * 异常：data 为空或不是 VTF 文件时抛 IllegalArgumentException
     */
    public static VpkVtfPreview decode(String path, byte[] data) {
        if (data == null || data.length < 64) {
            throw new IllegalArgumentException(".vtf 文件过小，缺少 VTF 文件头");
        }
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getInt(0) != 0x00465456) { // "VTF\0" 小端
            throw new IllegalArgumentException("不是有效的 VTF 文件（缺少 VTF 文件头）");
        }
        int major = buf.getInt(4);
        int minor = buf.getInt(8);
        long headerSizeLong = Integer.toUnsignedLong(buf.getInt(12));
        int width = Short.toUnsignedInt(buf.getShort(16));
        int height = Short.toUnsignedInt(buf.getShort(18));
        long flags = Integer.toUnsignedLong(buf.getInt(20));
        int frames = Short.toUnsignedInt(buf.getShort(24));
        int format = buf.getInt(52);
        int mipmapCount = Byte.toUnsignedInt(buf.get(56));
        int lowResFormat = buf.getInt(57);
        int lowResWidth = Byte.toUnsignedInt(buf.get(61));
        int lowResHeight = Byte.toUnsignedInt(buf.get(62));

        String formatName = formatName(format);
        if (major != 7) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "暂不支持 VTF " + major + "." + minor + " 版本，目前仅支持 7.x");
        }
        if (width <= 0 || height <= 0) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "贴图尺寸无效：" + width + "×" + height);
        }
        if ((long) width * height > MAX_PIXELS) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "贴图尺寸过大：" + width + "×" + height);
        }
        if (headerSizeLong < 63 || headerSizeLong > data.length) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "VTF 文件头长度字段异常：" + headerSizeLong);
        }
        int headerSize = (int) headerSizeLong;
        if (mipmapCount <= 0) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "贴图不含 mipmap 数据");
        }
        long pixelFormatSize = bytesPerPixel(format);
        if (pixelFormatSize <= 0) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "暂不支持解码的贴图格式：" + formatName + "（" + format + "）");
        }
        int safeFrames = Math.max(1, frames);

        // 低分辨率缩略图紧跟在文件头之后，会影响高分辨率数据的起始偏移
        // 注意 VTF 枚举里 NONE = -1（0xFFFFFFFF），其余格式从 0 开始依次递增
        long lowResSize = 0;
        if (lowResFormat != -1
                && lowResWidth > 0 && lowResHeight > 0) {
            long thumbSize = mipSize(lowResWidth, lowResHeight, lowResFormat);
            if (thumbSize > 0) {
                lowResSize = thumbSize;
            }
        }
        // 高分辨率 mipmap 按「最小 → 最大」顺序存放，最高分辨率（level 0）在最后
        long level0Offset = headerSize + lowResSize;
        for (int m = mipmapCount - 1; m >= 1; m--) {
            int mw = Math.max(1, width >> m);
            int mh = Math.max(1, height >> m);
            long size = mipSize(mw, mh, format);
            if (size <= 0) {
                return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                        "暂不支持解码的贴图格式：" + formatName + "（" + format + "）");
            }
            level0Offset += size * safeFrames;
        }
        if (level0Offset < 0 || level0Offset >= data.length) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "VTF 像素数据不完整（可能被截断）");
        }
        long frame0Size = mipSize(width, height, format);
        if (level0Offset + frame0Size > data.length) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "VTF 像素数据不完整（可能被截断）");
        }

        byte[] rgba = new byte[width * height * 4];
        try {
            decodeImage(data, (int) level0Offset, width, height, format, rgba);
            // 实测 L4D2 的 VTF 扫描线本身就是自上而下存放，直接编码即可（无需翻转）
            byte[] png = encodePng(width, height, rgba);
            return new VpkVtfPreview(path, width, height, format, formatName,
                    mipmapCount, safeFrames, flags, true, null, png);
        } catch (RuntimeException | IOException e) {
            return invalid(path, width, height, format, formatName, mipmapCount, frames, flags,
                    "VTF 解码失败：" + e.getMessage());
        }
    }

    private static VpkVtfPreview invalid(String path, int width, int height, int format,
                                         String formatName, int mipmapCount, int frames,
                                         long flags, String reason) {
        return new VpkVtfPreview(path, width, height, format, formatName,
                mipmapCount, Math.max(1, frames), flags, false, reason, null);
    }

    /**
     * 单个像素字节数（VTF 枚举：NONE=-1，RGBA8888=0 起依次递增）。
     *
     * @return 单像素字节数；DXT 块压缩格式返回 1（仅作占位，实际按块计算）；未知返回 -1
     */
    private static long bytesPerPixel(int format) {
        return switch (format) {
            case 0, 1, 11, 12, 16, 23, 26 -> 4; // RGBA8888 / ABGR8888 / ARGB8888 / BGRA8888 / BGRX8888 / UVWQ8888 / UVLX8888
            case 2, 3 -> 3;                     // RGB888 / BGR888
            case 4, 6, 17, 18, 19, 21, 22 -> 2; // RGB565 / IA88 / BGR565 / BGRX5551 / BGRA4444 / BGRA5551 / UV88
            case 5, 7, 8 -> 1;                  // I8 / P8 / A8
            case 13, 20 -> 1;                   // DXT1 / DXT1_ONEBITALPHA（块压缩，按块计算）
            case 14, 15 -> 1;                   // DXT3 / DXT5
            default -> -1;
        };
    }

    /** @return 某一 mip 层的字节数（单帧）；不支持的格式返回 -1 */
    private static long mipSize(int width, int height, int format) {
        int blocksW = Math.max(1, (width + 3) / 4);
        int blocksH = Math.max(1, (height + 3) / 4);
        return switch (format) {
            case 13, 20 -> (long) blocksW * blocksH * 8;
            case 14, 15 -> (long) blocksW * blocksH * 16;
            default -> {
                long bpp = bytesPerPixel(format);
                yield bpp > 0 ? bpp * width * height : -1;
            }
        };
    }

    private static String formatName(int format) {
        return switch (format) {
            case -1 -> "NONE";
            case 0 -> "RGBA8888";
            case 1 -> "ABGR8888";
            case 2 -> "RGB888";
            case 3 -> "BGR888";
            case 4 -> "RGB565";
            case 5 -> "I8";
            case 6 -> "IA88";
            case 7 -> "P8";
            case 8 -> "A8";
            case 9 -> "RGB888_BLUESCREEN";
            case 10 -> "BGR888_BLUESCREEN";
            case 11 -> "ARGB8888";
            case 12 -> "BGRA8888";
            case 13 -> "DXT1";
            case 14 -> "DXT3";
            case 15 -> "DXT5";
            case 16 -> "BGRX8888";
            case 17 -> "BGR565";
            case 18 -> "BGRX5551";
            case 19 -> "BGRA4444";
            case 20 -> "DXT1_ONEBITALPHA";
            case 21 -> "BGRA5551";
            case 22 -> "UV88";
            case 23 -> "UVWQ8888";
            case 24 -> "RGBA16161616F";
            case 25 -> "RGBA16161616";
            case 26 -> "UVLX8888";
            default -> "UNKNOWN(" + format + ")";
        };
    }

    private static void decodeImage(byte[] src, int offset, int width, int height,
                                    int format, byte[] rgba) {
        switch (format) {
            case 13, 20 -> decodeDxt1(src, offset, width, height, rgba);
            case 14 -> decodeDxt3(src, offset, width, height, rgba);
            case 15 -> decodeDxt5(src, offset, width, height, rgba);
            default -> decodeUncompressed(src, offset, width, height, format, rgba);
        }
    }

    private static void decodeUncompressed(byte[] src, int offset, int width, int height,
                                           int format, byte[] rgba) {
        int p = offset;
        int dst = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int r;
                int g;
                int b;
                int a = 255;
                switch (format) {
                    case 0 -> { // RGBA8888
                        r = u8(src[p]); g = u8(src[p + 1]); b = u8(src[p + 2]); a = u8(src[p + 3]);
                        p += 4;
                    }
                    case 1 -> { // ABGR8888
                        a = u8(src[p]); b = u8(src[p + 1]); g = u8(src[p + 2]); r = u8(src[p + 3]);
                        p += 4;
                    }
                    case 11 -> { // ARGB8888
                        a = u8(src[p]); r = u8(src[p + 1]); g = u8(src[p + 2]); b = u8(src[p + 3]);
                        p += 4;
                    }
                    case 12, 16 -> { // BGRA8888 / BGRX8888
                        b = u8(src[p]); g = u8(src[p + 1]); r = u8(src[p + 2]);
                        a = format == 12 ? u8(src[p + 3]) : 255;
                        p += 4;
                    }
                    case 2 -> { // RGB888
                        r = u8(src[p]); g = u8(src[p + 1]); b = u8(src[p + 2]);
                        p += 3;
                    }
                    case 3 -> { // BGR888
                        b = u8(src[p]); g = u8(src[p + 1]); r = u8(src[p + 2]);
                        p += 3;
                    }
                    case 4 -> { // RGB565
                        int c = u16(src, p); p += 2;
                        int r5 = (c >> 11) & 31;
                        int g6 = (c >> 5) & 63;
                        int b5 = c & 31;
                        r = (r5 << 3) | (r5 >> 2);
                        g = (g6 << 2) | (g6 >> 4);
                        b = (b5 << 3) | (b5 >> 2);
                    }
                    case 17 -> { // BGR565
                        int c = u16(src, p); p += 2;
                        int b5 = (c >> 11) & 31;
                        int g6 = (c >> 5) & 63;
                        int r5 = c & 31;
                        r = (r5 << 3) | (r5 >> 2);
                        g = (g6 << 2) | (g6 >> 4);
                        b = (b5 << 3) | (b5 >> 2);
                    }
                    case 5 -> { // I8
                        int v = u8(src[p]); p += 1;
                        r = v; g = v; b = v;
                    }
                    case 6 -> { // IA88
                        int v = u8(src[p]); a = u8(src[p + 1]); p += 2;
                        r = v; g = v; b = v;
                    }
                    case 8 -> { // A8
                        r = 255; g = 255; b = 255; a = u8(src[p]); p += 1;
                    }
                    case 7 -> { // P8（调色板贴图仅能取灰度近似，预览用）
                        int v = u8(src[p]); p += 1;
                        r = v; g = v; b = v;
                    }
                    case 19 -> { // BGRA4444
                        int c = u16(src, p); p += 2;
                        b = ((c) & 15) * 17;
                        g = ((c >> 4) & 15) * 17;
                        r = ((c >> 8) & 15) * 17;
                        a = ((c >> 12) & 15) * 17;
                    }
                    case 21 -> { // BGRA5551（B 高位、A 最低位）
                        int c = u16(src, p); p += 2;
                        b = ((c >> 11) & 31) * 255 / 31;
                        g = ((c >> 6) & 31) * 255 / 31;
                        r = ((c >> 1) & 31) * 255 / 31;
                        a = (c & 1) == 0 ? 0 : 255;
                    }
                    case 18 -> { // BGRX5551
                        int c = u16(src, p); p += 2;
                        b = ((c >> 11) & 31) * 255 / 31;
                        g = ((c >> 6) & 31) * 255 / 31;
                        r = ((c >> 1) & 31) * 255 / 31;
                        a = 255;
                    }
                    case 22 -> { // UV88（调试用：U/V 作为灰度展示）
                        int u = u8(src[p]); int v = u8(src[p + 1]); p += 2;
                        r = u; g = v; b = 128;
                    }
                    case 23, 26 -> { // UVWQ8888 / UVLX8888
                        r = u8(src[p]); g = u8(src[p + 1]); b = u8(src[p + 2]); a = u8(src[p + 3]);
                        p += 4;
                    }
                    default -> throw new IllegalStateException("不支持的贴图格式：" + format);
                }
                rgba[dst++] = (byte) r;
                rgba[dst++] = (byte) g;
                rgba[dst++] = (byte) b;
                rgba[dst++] = (byte) a;
            }
        }
    }

    private static void decodeDxt1(byte[] src, int offset, int width, int height, byte[] rgba) {
        int blocksW = (width + 3) / 4;
        int blocksH = (height + 3) / 4;
        int[] palette = new int[4];
        int p = offset;
        for (int by = 0; by < blocksH; by++) {
            for (int bx = 0; bx < blocksW; bx++) {
                int c0 = u16(src, p);
                int c1 = u16(src, p + 2);
                int bits = (u8(src[p + 4])) | (u8(src[p + 5]) << 8)
                        | (u8(src[p + 6]) << 16) | (u8(src[p + 7]) << 24);
                p += 8;
                boolean fourColor = c0 > c1;
                int r0 = expand5((c0 >> 11) & 31);
                int g0 = expand6((c0 >> 5) & 63);
                int b0 = expand5(c0 & 31);
                int r1 = expand5((c1 >> 11) & 31);
                int g1 = expand6((c1 >> 5) & 63);
                int b1 = expand5(c1 & 31);
                palette[0] = argb(255, r0, g0, b0);
                palette[1] = argb(255, r1, g1, b1);
                if (fourColor) {
                    palette[2] = argb(255, (2 * r0 + r1) / 3, (2 * g0 + g1) / 3, (2 * b0 + b1) / 3);
                    palette[3] = argb(255, (r0 + 2 * r1) / 3, (g0 + 2 * g1) / 3, (b0 + 2 * b1) / 3);
                } else {
                    palette[2] = argb(255, (r0 + r1) / 2, (g0 + g1) / 2, (b0 + b1) / 2);
                    palette[3] = argb(0, 0, 0, 0);
                }
                for (int py = 0; py < 4; py++) {
                    int y = by * 4 + py;
                    if (y >= height) continue;
                    for (int px = 0; px < 4; px++) {
                        int x = bx * 4 + px;
                        if (x >= width) continue;
                        int code = (bits >>> (py * 4 + px) * 2) & 3;
                        putPixel(rgba, width, x, y, palette[code]);
                    }
                }
            }
        }
    }

    private static void decodeDxt3(byte[] src, int offset, int width, int height, byte[] rgba) {
        int blocksW = (width + 3) / 4;
        int blocksH = (height + 3) / 4;
        int[] palette = new int[4];
        int p = offset;
        for (int by = 0; by < blocksH; by++) {
            for (int bx = 0; bx < blocksW; bx++) {
                long alphaBits = 0;
                for (int i = 0; i < 8; i++) {
                    alphaBits |= ((long) u8(src[p + i])) << (8 * i);
                }
                int c0 = u16(src, p + 8);
                int c1 = u16(src, p + 10);
                int bits = (u8(src[p + 12])) | (u8(src[p + 13]) << 8)
                        | (u8(src[p + 14]) << 16) | (u8(src[p + 15]) << 24);
                p += 16;
                fillFourColorPalette(palette, c0, c1);
                for (int py = 0; py < 4; py++) {
                    int y = by * 4 + py;
                    if (y >= height) continue;
                    for (int px = 0; px < 4; px++) {
                        int x = bx * 4 + px;
                        if (x >= width) continue;
                        int idx = py * 4 + px;
                        int alpha4 = (int) ((alphaBits >>> (idx * 4)) & 15);
                        int alpha = alpha4 * 17;
                        int code = (bits >>> (idx * 2)) & 3;
                        putPixel(rgba, width, x, y, withAlpha(palette[code], alpha));
                    }
                }
            }
        }
    }

    private static void decodeDxt5(byte[] src, int offset, int width, int height, byte[] rgba) {
        int blocksW = (width + 3) / 4;
        int blocksH = (height + 3) / 4;
        int[] palette = new int[4];
        int[] alphaPalette = new int[8];
        int p = offset;
        for (int by = 0; by < blocksH; by++) {
            for (int bx = 0; bx < blocksW; bx++) {
                int a0 = u8(src[p]);
                int a1 = u8(src[p + 1]);
                long alphaBits = 0;
                for (int i = 0; i < 6; i++) {
                    alphaBits |= ((long) u8(src[p + 2 + i])) << (8 * i);
                }
                alphaPalette[0] = a0;
                alphaPalette[1] = a1;
                if (a0 > a1) {
                    for (int i = 1; i <= 6; i++) {
                        alphaPalette[i + 1] = ((7 - i) * a0 + i * a1) / 7;
                    }
                } else {
                    for (int i = 1; i <= 4; i++) {
                        alphaPalette[i + 1] = ((5 - i) * a0 + i * a1) / 5;
                    }
                    alphaPalette[6] = 0;
                    alphaPalette[7] = 255;
                }
                int c0 = u16(src, p + 8);
                int c1 = u16(src, p + 10);
                int bits = (u8(src[p + 12])) | (u8(src[p + 13]) << 8)
                        | (u8(src[p + 14]) << 16) | (u8(src[p + 15]) << 24);
                p += 16;
                fillFourColorPalette(palette, c0, c1);
                for (int py = 0; py < 4; py++) {
                    int y = by * 4 + py;
                    if (y >= height) continue;
                    for (int px = 0; px < 4; px++) {
                        int x = bx * 4 + px;
                        if (x >= width) continue;
                        int idx = py * 4 + px;
                        int alphaCode = (int) ((alphaBits >>> (idx * 3)) & 7);
                        int code = (bits >>> (idx * 2)) & 3;
                        putPixel(rgba, width, x, y,
                                withAlpha(palette[code], alphaPalette[alphaCode]));
                    }
                }
            }
        }
    }

    private static void fillFourColorPalette(int[] palette, int c0, int c1) {
        int r0 = expand5((c0 >> 11) & 31);
        int g0 = expand6((c0 >> 5) & 63);
        int b0 = expand5(c0 & 31);
        int r1 = expand5((c1 >> 11) & 31);
        int g1 = expand6((c1 >> 5) & 63);
        int b1 = expand5(c1 & 31);
        palette[0] = argb(255, r0, g0, b0);
        palette[1] = argb(255, r1, g1, b1);
        palette[2] = argb(255, (2 * r0 + r1) / 3, (2 * g0 + g1) / 3, (2 * b0 + b1) / 3);
        palette[3] = argb(255, (r0 + 2 * r1) / 3, (g0 + 2 * g1) / 3, (b0 + 2 * b1) / 3);
    }

    private static void putPixel(byte[] rgba, int width, int x, int y, int color) {
        int dst = (y * width + x) * 4;
        rgba[dst] = (byte) ((color >> 16) & 0xFF);
        rgba[dst + 1] = (byte) ((color >> 8) & 0xFF);
        rgba[dst + 2] = (byte) (color & 0xFF);
        rgba[dst + 3] = (byte) ((color >>> 24) & 0xFF);
    }

    private static int argb(int a, int r, int g, int b) {
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private static int expand5(int v) {
        return (v << 3) | (v >> 2);
    }

    private static int expand6(int v) {
        return (v << 2) | (v >> 4);
    }

    private static int u8(byte value) {
        return value & 0xFF;
    }

    private static int u16(byte[] src, int index) {
        return (src[index] & 0xFF) | ((src[index + 1] & 0xFF) << 8);
    }

    /** 纯 JDK PNG 编码器（RGBA 8 位、无滤波），避免 native 镜像依赖 AWT/ImageIO */
    private static byte[] encodePng(int width, int height, byte[] rgba) throws IOException {
        byte[] raw = new byte[(width * 4 + 1) * height];
        int rowBytes = width * 4;
        for (int y = 0; y < height; y++) {
            raw[y * (rowBytes + 1)] = 0;
            System.arraycopy(rgba, y * rowBytes, raw, y * (rowBytes + 1) + 1, rowBytes);
        }
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
        ByteArrayOutputStream compressed = new ByteArrayOutputStream(Math.max(1024, rgba.length / 4));
        try {
            deflater.setInput(raw);
            deflater.finish();
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) {
                int count = deflater.deflate(buffer);
                if (count > 0) {
                    compressed.write(buffer, 0, count);
                }
            }
        } finally {
            deflater.end();
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(compressed.size() + 128);
        out.write(new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
        ByteArrayOutputStream ihdr = new ByteArrayOutputStream(13);
        writeIntBigEndian(ihdr, width);
        writeIntBigEndian(ihdr, height);
        ihdr.write(8); // bit depth
        ihdr.write(6); // color type: RGBA
        ihdr.write(0); // compression
        ihdr.write(0); // filter
        ihdr.write(0); // interlace
        writeChunk(out, "IHDR", ihdr.toByteArray());
        writeChunk(out, "IDAT", compressed.toByteArray());
        writeChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data)
            throws IOException {
        writeIntBigEndian(out, data.length);
        byte[] typeBytes = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        out.write(typeBytes);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        writeIntBigEndian(out, (int) crc.getValue());
    }

    private static void writeIntBigEndian(ByteArrayOutputStream out, int value) {
        out.write((value >>> 24) & 0xFF);
        out.write((value >>> 16) & 0xFF);
        out.write((value >>> 8) & 0xFF);
        out.write(value & 0xFF);
    }
}