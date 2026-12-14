package net.kick.bis.domain.conflict.service;

/*
 * 文件职责：读取冲突文件中某个文本条目的内容，供冲突页「打开」预览使用。
 * 所属层：领域服务层（domain.conflict），由 ConflictController 调用。
 * 关键依赖：VpkArchive（VPK 索引与条目字节读取）。
 * 数据流：addons 目录 + VPK 路径 + 内部文件路径 → 校验路径归属 → 条目定位 → 字节解码 → 文本预览结果。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;
import net.kick.bis.domain.vpk.service.support.VpkArchive;
import net.kick.bis.types.enums.ModLocationEnum;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * 冲突文件文本预览。
 *
 * <p>只允许读取 addons 根目录与 addons/workshop 下的 .vpk：冲突检测只扫描这两处，
 * 预览接口也按同一范围收紧，避免客户端传入任意路径读取磁盘文件。
 *
 * <p>编码策略：先按 BOM 判定 UTF-8 / UTF-16，再严格尝试 UTF-8，最后回退 GB18030；
 * 含 NUL 或控制字符比例过高的内容按二进制拒绝，不做“强行当文本打开”。
 *
 * <p>生命周期：Spring 单例（@Service），无可变字段，可并发调用。
 * <p>线程安全：每次请求独立打开 VpkArchive，RandomAccessFile 不跨请求共享。
 */
@Slf4j
@Service
public class ConflictTextService implements IConflictTextService {

    /** 预览体积上限：VPK 内文本配置通常几十 KB，超过 1 MB 直接拒绝，避免接口与前端卡顿 */
    private static final int MAX_PREVIEW_BYTES = 1024 * 1024;

    /** 非空白控制字符占比上限：超过 5% 视为二进制，避免把资源文件当文本展示 */
    private static final int CONTROL_CHAR_RATIO = 20;

    @Override
    public ConflictTextPreview read(Path addonDir, String vpkPath, String filePath) throws IOException {
        if (addonDir == null) {
            throw new IllegalArgumentException("addons 目录为空");
        }
        if (vpkPath == null || vpkPath.isBlank()) {
            throw new IllegalArgumentException("VPK 路径为空");
        }

        Path root = addonDir.toAbsolutePath().normalize();
        Path vpk = Path.of(vpkPath).toAbsolutePath().normalize();
        requireAllowedVpk(root, vpk);

        String virtualPath = normalizeVirtualPath(filePath);
        try (VpkArchive archive = VpkArchive.open(vpk)) {
            VpkArchive.Entry entry = archive.findByPath(virtualPath);
            if (entry == null) {
                throw new IllegalArgumentException("该 Mod 中不存在此文件：" + virtualPath);
            }
            long size = (long) entry.length() + entry.preload().length;
            if (size > MAX_PREVIEW_BYTES) {
                throw new IllegalArgumentException(
                        String.format(Locale.ROOT, "文件过大（%.1f KB），暂不支持文本预览", size / 1024.0));
            }
            byte[] data = archive.read(entry);
            if (data == null) {
                throw new IllegalArgumentException("文件位于外部归档，暂不支持预览：" + virtualPath);
            }
            DecodedText decoded = decodeText(data, virtualPath);
            String content = decoded.text().replace("\r\n", "\n").replace('\r', '\n');
            return ConflictTextPreview.builder()
                    .vpkName(vpk.getFileName().toString())
                    .vpkPath(vpk.toString())
                    .filePath(entry.path())
                    .content(content)
                    .encoding(decoded.encoding())
                    .sizeBytes(size)
                    .lineCount(1 + (int) content.chars().filter(ch -> ch == '\n').count())
                    .build();
        }
    }

    /**
     * 校验 VPK 位于 addons 根目录或其 workshop 子目录。
     *
     * <p>用相对层级判断而不是字符串前缀，避免 addons-other/xxx.vpk 这类同前缀目录绕过；
     * workshop 子目录名大小写不敏感，兼容 Windows。
     */
    private static void requireAllowedVpk(Path root, Path vpk) {
        if (!vpk.startsWith(root)) {
            throw new IllegalArgumentException("只能预览 addons 目录内的 VPK");
        }
        Path relative = root.relativize(vpk);
        int depth = relative.getNameCount();
        boolean directChild = depth == 1;
        boolean workshopChild = depth == 2
                && relative.getName(0).toString().equalsIgnoreCase(ModLocationEnum.WORKSHOP.getValue());
        if (!directChild && !workshopChild) {
            throw new IllegalArgumentException("只能预览 addons 根目录或 workshop 下的 VPK");
        }
        if (!vpk.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".vpk")) {
            throw new IllegalArgumentException("只支持预览 .vpk 文件");
        }
        if (!Files.isRegularFile(vpk)) {
            throw new IllegalArgumentException("VPK 不存在：" + vpk);
        }
    }

    /** 内部路径归一化：拒绝空路径、绝对路径与 ../ 越界，统一使用 / */
    private static String normalizeVirtualPath(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            throw new IllegalArgumentException("文件路径为空");
        }
        String path = filePath.replace('\\', '/').trim();
        if (path.startsWith("/")) {
            throw new IllegalArgumentException("非法文件路径：" + filePath);
        }
        for (String segment : path.split("/")) {
            if (segment.equals("..")) {
                throw new IllegalArgumentException("非法文件路径：" + filePath);
            }
        }
        return path;
    }

    /** 解码结果：文本 + 实际编码名称 */
    private record DecodedText(String text, String encoding) {
    }

    /**
     * 按 BOM → UTF-8 → GB18030 的顺序解码；含 NUL 或控制字符过多的内容按二进制拒绝。
     */
    private static DecodedText decodeText(byte[] data, String path) {
        if (data.length == 0) {
            return new DecodedText("", "UTF-8");
        }

        // BOM 优先：UTF-16 内容天然含 NUL，必须先于二进制判定处理
        if (data.length >= 3
                && data[0] == (byte) 0xEF && data[1] == (byte) 0xBB && data[2] == (byte) 0xBF) {
            return decodeWithBom(data, 3, StandardCharsets.UTF_8, "UTF-8 BOM", path);
        }
        if (data.length >= 2 && data[0] == (byte) 0xFF && data[1] == (byte) 0xFE) {
            return decodeWithBom(data, 2, StandardCharsets.UTF_16LE, "UTF-16 LE", path);
        }
        if (data.length >= 2 && data[0] == (byte) 0xFE && data[1] == (byte) 0xFF) {
            return decodeWithBom(data, 2, StandardCharsets.UTF_16BE, "UTF-16 BE", path);
        }

        requireTextShaped(data, path);

        String utf8 = decodeStrict(data, StandardCharsets.UTF_8);
        if (utf8 != null) {
            return new DecodedText(utf8, "UTF-8");
        }
        String gb = decodeStrict(data, Charset.forName("GB18030"));
        if (gb != null) {
            return new DecodedText(gb, "GB18030");
        }
        throw new IllegalArgumentException("无法识别文本编码，可能不是纯文本文件：" + path);
    }

    private static DecodedText decodeWithBom(byte[] data, int offset, Charset charset, String label, String path) {
        byte[] body = new byte[data.length - offset];
        System.arraycopy(data, offset, body, 0, body.length);
        String text = decodeStrict(body, charset);
        if (text == null) {
            throw new IllegalArgumentException("文本解码失败（" + label + "）：" + path);
        }
        return new DecodedText(text, label);
    }

    /**
     * 二进制粗筛：含 NUL 直接拒绝；非空白控制字符超过 5% 也拒绝。
     * 只用于决定是否允许预览，不参与后续解码。
     */
    private static void requireTextShaped(byte[] data, String path) {
        int control = 0;
        for (byte value : data) {
            int ch = value & 0xFF;
            if (ch == 0) {
                throw new IllegalArgumentException("该文件不是文本文件（含二进制数据）：" + path);
            }
            boolean allowedControl = ch == '\t' || ch == '\n' || ch == '\r' || ch == '\f';
            if (ch < 0x20 && !allowedControl) {
                control++;
            }
        }
        if (data.length > 32 && control * CONTROL_CHAR_RATIO > data.length) {
            throw new IllegalArgumentException("该文件不是文本文件（控制字符过多）：" + path);
        }
    }

    /** 严格解码：遇到非法字节返回 null，交给下一个候选编码，不产出替换字符 */
    private static String decodeStrict(byte[] data, Charset charset) {
        CharsetDecoder decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }
}
