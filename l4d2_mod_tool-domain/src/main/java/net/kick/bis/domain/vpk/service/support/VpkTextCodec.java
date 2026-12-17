package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：VPK 内文本条目的编码识别、解码与按原编码回写。
 * 所属领域：vpk。
 * 关键依赖：仅 JDK Charset，无 AWT/IO 依赖，兼容 GraalVM native。
 * 数据流：字节 → BOM/UTF-8/GB18030 识别 → LF 文本；保存时按 encoding + newline 还原字节。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * VPK 文本编解码工具。
 *
 * <p>L4D2 的 addoninfo、mission、VMT、RES 等文本既有 UTF-8，也有社区工具写出的
 * GB18030/ANSI。预览与编辑必须保留原编码和换行，否则保存后可能让游戏读不出中文。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：只使用局部变量，可并发调用。
 */
public final class VpkTextCodec {

    /** 允许直接按文本编辑的扩展名；未列出的二进制文件不进入文本编辑器 */
    private static final Set<String> TEXT_EXTENSIONS = Set.of(
            "txt", "cfg", "res", "vmt", "nut", "nuc", "json", "vdf", "lst", "ini",
            "xml", "lua", "js", "css", "html", "md", "bat", "script", "rad", "ent", "fgd",
            // 冲突页文本预览列表还包含 vscript / yaml / yml，编辑写回保持同一口径
            "vscript", "yaml", "yml",
            // L4D2 的 .vcd 是文本 Choreo（// Choreo version 1）脚本，可直接预览与编辑
            "vcd"
    );

    private static final Charset GB18030 = Charset.forName("GB18030");

    private VpkTextCodec() {
    }

    /** @return 路径是否属于可直接文本编辑的类型 */
    public static boolean isTextPath(String path) {
        String extension = extension(path);
        return !extension.isEmpty() && TEXT_EXTENSIONS.contains(extension);
    }

    /** @return 小写扩展名；没有扩展名时返回空串 */
    public static String extension(String path) {
        if (path == null) {
            return "";
        }
        String name = path.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        int dot = name.lastIndexOf('.');
        return dot >= 0 && dot + 1 < name.length()
                ? name.substring(dot + 1).toLowerCase(Locale.ROOT)
                : "";
    }

    /**
     * 解码文本并保留原始编码/换行信息。
     *
     * @param path      条目路径，仅用于结果回显
     * @param data      原始字节（可能是截断后的预览片段）
     * @param truncated 是否只读取了开头一段
     * @param totalSize 条目完整长度
     * @return 统一为 LF 的文本与编码信息
     */
    public static VpkTextFile decode(String path, byte[] data, boolean truncated, long totalSize) {
        byte[] source = data == null ? new byte[0] : data;
        String encoding = "utf-8";
        int offset = 0;
        if (startsWith(source, 0xEF, 0xBB, 0xBF)) {
            encoding = "utf-8-bom";
            offset = 3;
        } else if (startsWith(source, 0xFF, 0xFE)) {
            encoding = "utf-16le";
            offset = 2;
        } else if (startsWith(source, 0xFE, 0xFF)) {
            encoding = "utf-16be";
            offset = 2;
        }

        byte[] body = offset == 0 ? source : java.util.Arrays.copyOfRange(source, offset, source.length);
        Decoded decoded = decodeBody(body, encoding, truncated);
        // 只有未声明 BOM 的普通文本才需要回写实际探测到的编码；
        // UTF-8 BOM / UTF-16 的编码标识必须保留，否则保存时会丢失 BOM。
        String actualEncoding = "utf-8".equals(encoding) ? decoded.encoding() : encoding;
        String text = decoded.text();
        String newline = text.contains("\r\n") ? "crlf" : "lf";
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        return new VpkTextFile(path, normalized, actualEncoding, newline, totalSize, truncated);
    }

    /**
     * 按原编码与换行方式编码文本。
     *
     * @param content  编辑器中的文本（统一 LF 或任意换行）
     * @param encoding 原始编码标识
     * @param newline  原始换行方式：crlf / lf
     * @return 可直接写回 VPK 的字节
     */
    public static byte[] encode(String content, String encoding, String newline) {
        String normalized = content == null ? "" : content.replace("\r\n", "\n").replace('\r', '\n');
        if ("crlf".equals(newline)) {
            normalized = normalized.replace("\n", "\r\n");
        }
        String enc = encoding == null ? "utf-8" : encoding.toLowerCase(Locale.ROOT);
        byte[] body = switch (enc) {
            case "utf-8-bom" -> normalized.getBytes(StandardCharsets.UTF_8);
            case "utf-16le" -> normalized.getBytes(StandardCharsets.UTF_16LE);
            case "utf-16be" -> normalized.getBytes(StandardCharsets.UTF_16BE);
            case "gb18030" -> normalized.getBytes(GB18030);
            default -> normalized.getBytes(StandardCharsets.UTF_8);
        };
        return switch (enc) {
            case "utf-8-bom" -> concat(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, body);
            case "utf-16le" -> concat(new byte[]{(byte) 0xFF, (byte) 0xFE}, body);
            case "utf-16be" -> concat(new byte[]{(byte) 0xFE, (byte) 0xFF}, body);
            default -> body;
        };
    }

    private static Decoded decodeBody(byte[] body, String encoding, boolean truncated) {
        if ("utf-16le".equals(encoding)) {
            return new Decoded(new String(body, StandardCharsets.UTF_16LE), encoding);
        }
        if ("utf-16be".equals(encoding)) {
            return new Decoded(new String(body, StandardCharsets.UTF_16BE), encoding);
        }
        if ("gb18030".equals(encoding)) {
            return new Decoded(new String(body, GB18030), encoding);
        }
        if (truncated) {
            // 截断可能落在多字节字符中间，预览使用替换字符而不是让整段读取失败
            return new Decoded(new String(body, StandardCharsets.UTF_8), "utf-8");
        }
        try {
            return new Decoded(strictDecode(body, StandardCharsets.UTF_8), "utf-8");
        } catch (CharacterCodingException ignored) {
            // 社区 Mod 常见 GBK/GB18030：必须把探测结果带回去，
            // 否则预览显示正常、编辑保存却按 UTF-8 写回，中文会变乱码。
            try {
                return new Decoded(strictDecode(body, GB18030), "gb18030");
            } catch (CharacterCodingException alsoInvalid) {
                return new Decoded(new String(body, GB18030), "gb18030");
            }
        }
    }

    private static String strictDecode(byte[] data, Charset charset) throws CharacterCodingException {
        CharBuffer chars = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data));
        return chars.toString();
    }

    private static boolean startsWith(byte[] data, int... prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((data[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] all = new byte[first.length + second.length];
        System.arraycopy(first, 0, all, 0, first.length);
        System.arraycopy(second, 0, all, first.length, second.length);
        return all;
    }

    /** 解码结果：文本 + 实际使用的编码（UTF-8 失败回退 GB18030 时用于保存回写） */
    private record Decoded(String text, String encoding) {
    }
}