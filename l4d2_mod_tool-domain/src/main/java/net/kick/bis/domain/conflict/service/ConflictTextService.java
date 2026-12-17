package net.kick.bis.domain.conflict.service;

/*
 * 文件职责：读取冲突文件中某个文本条目的内容，供冲突页「打开」预览使用。
 * 所属层：领域服务层（domain.conflict），由 ConflictController 调用。
 * 关键依赖：VpkArchive（VPK 索引与条目字节读取）。
 * 数据流：addons 目录 + VPK 路径 + 内部文件路径 → 校验路径归属 → 条目定位 → 字节解码 → 文本预览结果。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.service.IVpkContentService;
import net.kick.bis.domain.vpk.service.support.VpkArchive;
import net.kick.bis.domain.vpk.service.support.VpkNucCodec;
import net.kick.bis.domain.vpk.service.support.VpkPathGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;

/**
 * 冲突文件文本预览与保存。
 *
 * <p>只允许访问 addons 根目录与 addons/workshop 下的 .vpk：冲突检测只扫描这两处，
 * 预览与保存接口也按同一范围收紧，避免客户端传入任意路径读写磁盘文件。
 *
 * <p>编码策略：先按 BOM 判定 UTF-8 / UTF-16，再严格尝试 UTF-8，最后回退 GB18030；
 * 含 NUL 或控制字符比例过高的内容按二进制拒绝，不做“强行当文本打开”。
 * 保存时复用 VPK 编辑会话，按原编码与换行方式写回工作区并提交重建。
 *
 * <p>生命周期：Spring 单例（@Service），无可变字段，可并发调用。
 * <p>线程安全：每次请求独立打开 VpkArchive，RandomAccessFile 不跨请求共享；编辑会话并发由 VpkContentService 控制。
 */
@Slf4j
@Service
public class ConflictTextService implements IConflictTextService {

    /** 预览体积上限：VPK 内文本配置通常几十 KB，超过 1 MB 直接拒绝，避免接口与前端卡顿 */
    private static final int MAX_PREVIEW_BYTES = 1024 * 1024;

    /** 非空白控制字符占比上限：超过 5% 视为二进制，避免把资源文件当文本展示 */
    private static final int CONTROL_CHAR_RATIO = 20;

    @Autowired
    private IVpkContentService vpkContentService;

    @Override
    public ConflictTextPreview read(Path addonDir, String vpkPath, String filePath) throws IOException {
        if (addonDir == null) {
            throw new IllegalArgumentException("addons 目录为空");
        }
        if (vpkPath == null || vpkPath.isBlank()) {
            throw new IllegalArgumentException("VPK 路径为空");
        }

        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        String virtualPath = VpkPathGuard.normalizeVirtualPath(filePath);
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
            // .nuc 是加密的 .nut 源码：与 VPK 浏览页同口径，预览前先解密再当文本解码
            if (VpkNucCodec.isNuc(virtualPath) && VpkNucCodec.isEncrypted(data)) {
                data = VpkNucCodec.decrypt(data);
            }
            DecodedText decoded = decodeText(data, virtualPath);
            String content = decoded.text().replace("\r\n", "\n").replace('\r', '\n');
            return ConflictTextPreview.builder()
                    .vpkName(vpk.getFileName().toString())
                    .vpkPath(vpk.toString())
                    .filePath(entry.path())
                    .content(content)
                    .encoding(decoded.encoding())
                    .encodingId(decoded.encodingId())
                    .newline(decoded.newline())
                    .sizeBytes(size)
                    .lineCount(1 + (int) content.chars().filter(ch -> ch == '\n').count())
                    .build();
        }
    }

    @Override
    public VpkCommitResult save(Path addonDir, String vpkPath, String filePath,
                                String content, String encoding, String newline) throws IOException {
        if (addonDir == null) {
            throw new IllegalArgumentException("addons 目录为空");
        }
        if (vpkPath == null || vpkPath.isBlank()) {
            throw new IllegalArgumentException("VPK 路径为空");
        }
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        String virtualPath = VpkPathGuard.normalizeVirtualPath(filePath);

        VpkEditSessionInfo session = vpkContentService.beginEdit(vpk);
        String sessionId = session == null ? null : session.getSessionId();
        if (sessionId == null || !session.isEditable()) {
            String reason = session == null ? null : session.getEditBlockedReason();
            throw new IllegalArgumentException(reason == null || reason.isBlank()
                    ? "当前 Mod 暂不支持编辑" : reason);
        }
        // 保存时沿用预览探测出的原编码与原换行方式；未传时退回 UTF-8 + LF
        String safeEncoding = encoding == null || encoding.isBlank() ? "utf-8" : encoding;
        String safeNewline = "crlf".equals(newline) ? "crlf" : "lf";
        try {
            vpkContentService.writeEditText(sessionId, virtualPath, content, safeEncoding, safeNewline);
            return vpkContentService.commit(sessionId);
        } catch (IOException | RuntimeException e) {
            // 写入或提交失败时丢弃本次临时会话，原 VPK 在提交前不会被替换
            vpkContentService.cancel(sessionId);
            throw e;
        }
    }

    /** 解码结果：文本 + 编码展示名 + 编码标识 + 原始换行方式 */
    private record DecodedText(String text, String encoding, String encodingId, String newline) {
    }

    /**
     * 按 BOM → UTF-8 → GB18030 的顺序解码；含 NUL 或控制字符过多的内容按二进制拒绝。
     */
    private static DecodedText decodeText(byte[] data, String path) {
        if (data.length == 0) {
            return new DecodedText("", "UTF-8", "utf-8", "lf");
        }

        // BOM 优先：UTF-16 内容天然含 NUL，必须先于二进制判定处理
        if (data.length >= 3
                && data[0] == (byte) 0xEF && data[1] == (byte) 0xBB && data[2] == (byte) 0xBF) {
            return decodeWithBom(data, 3, StandardCharsets.UTF_8, "UTF-8 BOM", "utf-8-bom", path);
        }
        if (data.length >= 2 && data[0] == (byte) 0xFF && data[1] == (byte) 0xFE) {
            return decodeWithBom(data, 2, StandardCharsets.UTF_16LE, "UTF-16 LE", "utf-16le", path);
        }
        if (data.length >= 2 && data[0] == (byte) 0xFE && data[1] == (byte) 0xFF) {
            return decodeWithBom(data, 2, StandardCharsets.UTF_16BE, "UTF-16 BE", "utf-16be", path);
        }

        requireTextShaped(data, path);

        String utf8 = decodeStrict(data, StandardCharsets.UTF_8);
        if (utf8 != null) {
            return new DecodedText(utf8, "UTF-8", "utf-8", detectNewline(utf8));
        }
        String gb = decodeStrict(data, Charset.forName("GB18030"));
        if (gb != null) {
            return new DecodedText(gb, "GB18030", "gb18030", detectNewline(gb));
        }
        throw new IllegalArgumentException("无法识别文本编码，可能不是纯文本文件：" + path);
    }

    private static DecodedText decodeWithBom(byte[] data, int offset, Charset charset,
                                             String label, String encodingId, String path) {
        byte[] body = new byte[data.length - offset];
        System.arraycopy(data, offset, body, 0, body.length);
        String text = decodeStrict(body, charset);
        if (text == null) {
            throw new IllegalArgumentException("文本解码失败（" + label + "）：" + path);
        }
        return new DecodedText(text, label, encodingId, detectNewline(text));
    }

    /** 换行探测必须在归一化前做，保存时才不会把 CRLF 文件改成 LF */
    private static String detectNewline(String text) {
        return text.contains("\r\n") ? "crlf" : "lf";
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
