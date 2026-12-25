package net.kick.bis.domain.vpk.service;

/*
 * 文件职责：VPK 只读浏览、文本/图片预览、写时复制编辑会话与保存重建。
 * 所属领域：vpk。
 * 关键依赖：VpkArchive（随机读）、VpkTextCodec（编码）、VpkRewriter（重建）、VpkEditSession（工作区）。
 * 数据流：浏览只读目录树；预览按 offset 读取；编辑只落地被修改的文件；提交时流式重建并原子替换。
 * 结构说明：浏览不创建临时目录；编辑会话是唯一会写临时文件的分支。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.vpk.model.valobj.VpkBspPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkContentEntry;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkFileData;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkNavPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPhyInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;
import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;
import net.kick.bis.domain.vpk.service.support.VpkArchive;
import net.kick.bis.domain.vpk.service.support.VpkBspDecoder;
import net.kick.bis.domain.vpk.service.support.VpkContentTypes;
import net.kick.bis.domain.vpk.service.support.VpkEditSession;
import net.kick.bis.domain.vpk.service.support.VpkModelDecoder;
import net.kick.bis.domain.vpk.service.support.VpkModelMeshCodec;
import net.kick.bis.domain.vpk.service.support.VpkModelObjWriter;
import net.kick.bis.domain.vpk.service.support.VpkNavDecoder;
import net.kick.bis.domain.vpk.service.support.VpkNucCodec;
import net.kick.bis.domain.vpk.service.support.VpkPcfDecoder;
import net.kick.bis.domain.vpk.service.support.VpkPhyDecoder;
import net.kick.bis.domain.vpk.service.support.VpkRewriter;
import net.kick.bis.domain.vpk.service.support.VpkSources;
import net.kick.bis.domain.vpk.service.support.VpkTextCodec;
import net.kick.bis.domain.vpk.service.support.VpkVtfDecoder;
import net.kick.bis.types.common.FileTypeConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * VPK 浏览与编辑服务。
 *
 * <p>设计边界：
 * <ul>
 *   <li>浏览：只读目录树，不创建临时目录；预览按 offset 读取，最多读 maxBytes。</li>
 *   <li>编辑：用户点“编辑”才创建会话，只把该条目落到临时工作区；未修改条目不复制。</li>
 *   <li>保存：把工作区脏文件应用回原归档，流式重建 v1 单卷 VPK，备份后原子替换。</li>
 * </ul>
 *
 * <p>生命周期：Spring 单例（@Service）。sessions 保存活跃编辑会话，提交/取消后移除；
 * 创建新会话时会清理超过 2 小时未访问的会话。
 * <p>线程安全：sessions 使用 ConcurrentHashMap；同一会话的读写与提交在 session 对象上同步。
 * 不同 VPK 可并行编辑；同一 VPK 的两个会话同时提交时，后提交者可能覆盖前者，当前不做跨会话锁。
 * <p>持有的可变状态：sessions（会话 ID → 会话工作区）。
 */
@Slf4j
@Service
public class VpkContentService implements IVpkContentService {

    private static final int MAX_ENTRIES = 20_000;
    private static final int MAX_PREVIEW_BYTES = 32 * 1024 * 1024;
    private static final long MAX_EDIT_BYTES = 8L * 1024 * 1024;
    /** 导入替换允许的单文件上限；VPK 本身不整体加载，只有被替换文件落工作区。 */
    private static final long MAX_REPLACE_BYTES = 256L * 1024 * 1024;
    private static final long SESSION_TTL_MS = 2L * 60 * 60 * 1000;
    /** 探测 .nuc 是密文还是明文时最多读取的开头字节数 */
    private static final int NUC_PROBE_BYTES = 4096;
    private static final DateTimeFormatter BACKUP_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Map<String, VpkEditSession> sessions = new ConcurrentHashMap<>();

    @Autowired
    private VpkMaterialLibrary materialLibrary;

    @Override
    public VpkContent content(Path vpkPath) throws IOException {
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            List<VpkArchive.Entry> all = archive.entries();
            boolean external = all.stream().anyMatch(entry -> !VpkArchive.isEmbedded(entry));
            String blockedReason = editBlockedReason(archive.version(), external);
            List<VpkContentEntry> entries = new ArrayList<>(Math.min(all.size(), MAX_ENTRIES));
            long totalBytes = 0L;
            for (VpkArchive.Entry entry : all) {
                totalBytes += VpkArchive.totalSize(entry);
                if (entries.size() < MAX_ENTRIES) {
                    entries.add(new VpkContentEntry(entry.path(), VpkArchive.totalSize(entry),
                            !VpkArchive.isEmbedded(entry)));
                }
            }
            return new VpkContent(archive.version(), all.size(), totalBytes,
                    blockedReason == null, blockedReason, all.size() > entries.size(), List.copyOf(entries));
        }
    }

    @Override
    public VpkFileData file(Path vpkPath, String entryPath, int maxBytes) throws IOException {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("读取上限必须大于 0");
        }
        int limit = Math.min(maxBytes, MAX_PREVIEW_BYTES);
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
            long total = VpkArchive.totalSize(entry);
            byte[] data = archive.read(entry, limit);
            return new VpkFileData(entry.path(), data, total, data.length < total);
        }
    }

    @Override
    public VpkTextFile text(Path vpkPath, String entryPath, int maxBytes) throws IOException {
        requireTextPath(entryPath);
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("读取上限必须大于 0");
        }
        int limit = Math.min(maxBytes, MAX_PREVIEW_BYTES);
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
            long total = VpkArchive.totalSize(entry);
            byte[] data = archive.read(entry, limit);
            boolean truncated = data.length < total;
            if (VpkNucCodec.isNuc(entry.path()) && VpkNucCodec.isEncrypted(data)) {
                // 预览截断时残块不是完整密文，只保留完整块解出的明文
                data = truncated ? VpkNucCodec.decryptPrefix(data) : VpkNucCodec.decrypt(data);
            }
            return VpkTextCodec.decode(entry.path(), data, truncated, total);
        }
    }

    @Override
    public VpkVtfPreview vtf(Path vpkPath, String entryPath) throws IOException {
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
            long total = VpkArchive.totalSize(entry);
            if (total > MAX_PREVIEW_BYTES) {
                throw new IllegalArgumentException("贴图超过 32MB，暂不支持预览");
            }
            byte[] data = archive.read(entry);
            return VpkVtfDecoder.decode(entry.path(), data);
        }
    }

    @Override
    public VpkPcfPreview pcf(Path vpkPath, String entryPath) throws IOException {
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
            long total = VpkArchive.totalSize(entry);
            if (total > MAX_PREVIEW_BYTES) {
                throw new IllegalArgumentException("粒子文件超过 32MB，暂不支持预览");
            }
            byte[] data = archive.read(entry);
            return VpkPcfDecoder.decode(entry.path(), data);
        }
    }

    @Override
    public VpkBspPreview bsp(Path vpkPath, String entryPath) throws IOException {
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
            long total = VpkArchive.totalSize(entry);
            return VpkBspDecoder.decode(entry.path(), total,
                    (offset, length) -> archive.readRange(entry, offset, length));
        }
    }

    @Override
    public VpkNavPreview nav(Path vpkPath, String entryPath) throws IOException {
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
            long total = VpkArchive.totalSize(entry);
            if (total > MAX_PREVIEW_BYTES) {
                throw new IllegalArgumentException("导航网格文件超过 32MB，暂不支持预览");
            }
            byte[] data = archive.read(entry);
            return VpkNavDecoder.decode(entry.path(), data);
        }
    }

    @Override
    public VpkModelPreview model(Path vpkPath, String entryPath) throws IOException {
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            return decode(archive, vpkPath, entryPath).preview();
        }
    }

    @Override
    public byte[] modelMesh(Path vpkPath, String entryPath) throws IOException {
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            return VpkModelMeshCodec.encode(decode(archive, vpkPath, entryPath));
        }
    }

    @Override
    public VpkVtfPreview modelTexture(Path vpkPath, String entryPath) throws IOException {
        requireVtfPath(entryPath);
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            byte[] data = materialSource(archive, vpkPath).read(entryPath);
            if (data == null) {
                throw new IllegalArgumentException("贴图不存在：" + entryPath);
            }
            return VpkVtfDecoder.decode(entryPath, data);
        }
    }

    @Override
    public VpkPhyInfo phy(Path vpkPath, String entryPath) throws IOException {
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
            long total = VpkArchive.totalSize(entry);
            if (total > MAX_PREVIEW_BYTES) {
                throw new IllegalArgumentException("物理碰撞文件超过 32MB，暂不支持预览");
            }
            byte[] data = archive.read(entry);
            return VpkPhyDecoder.decode(entry.path(), data);
        }
    }

    /** 解码模型三件套：结构文件限当前 VPK 内读取；材质可以落到同目录其他 VPK 与游戏本体 */
    private VpkModelDecoder.Result decode(VpkArchive archive, Path vpkPath, String entryPath) throws IOException {
        requireModelPath(entryPath);
        VpkModelDecoder.Source modelSource = VpkSources.archive(archive, VpkModelDecoder.MAX_FILE_BYTES,
                VpkSources.ORIGIN_CURRENT);
        return VpkModelDecoder.decode(entryPath, modelSource, materialSource(archive, vpkPath));
    }

    /** 解码编辑会话中的模型：被替换过的文件优先取工作区版本 */
    private VpkModelDecoder.Result decodeSession(VpkEditSession session, String entryPath) throws IOException {
        requireModelPath(entryPath);
        VpkModelDecoder.Source modelSource = VpkSources.session(session, VpkModelDecoder.MAX_FILE_BYTES);
        VpkModelDecoder.Source materialSource = VpkSources.chain(
                VpkSources.session(session, MAX_PREVIEW_BYTES),
                materialLibrary.source(session.source()));
        return VpkModelDecoder.decode(entryPath, modelSource, materialSource);
    }

    /** 材质来源：当前 VPK → 同目录其他 VPK → 游戏本体 */
    private VpkModelDecoder.Source materialSource(VpkArchive archive, Path vpkPath) throws IOException {
        return VpkSources.chain(
                VpkSources.archive(archive, MAX_PREVIEW_BYTES, VpkSources.ORIGIN_CURRENT),
                materialLibrary.source(vpkPath));
    }

    private void requireModelPath(String entryPath) {
        if (!VpkModelDecoder.isModelPath(entryPath)) {
            throw new IllegalArgumentException("该文件不是可预览的模型文件：" + entryPath);
        }
    }

    /** 模型贴图接口只接受 .vtf 路径：路径来自 /model 返回的 texturePath，不接收任意文件 */
    private void requireVtfPath(String entryPath) {
        if (entryPath == null || entryPath.isBlank()
                || !VpkContentTypes.extension(entryPath).equals(FileTypeConstants.VTF)) {
            throw new IllegalArgumentException("模型贴图必须是 .vtf 文件：" + entryPath);
        }
    }

    @Override
    public VpkEditSessionInfo beginEdit(Path vpkPath) throws IOException {
        cleanupExpired();
        String fileName = vpkPath.getFileName() == null ? "" : vpkPath.getFileName().toString();
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            boolean external = archive.entries().stream().anyMatch(entry -> !VpkArchive.isEmbedded(entry));
            String blockedReason = editBlockedReason(archive.version(), external);
            if (blockedReason != null) {
                return new VpkEditSessionInfo(null, fileName, false, blockedReason, 0);
            }
        }
        VpkEditSession session = VpkEditSession.create(vpkPath);
        sessions.put(session.id(), session);
        log.info("创建 VPK 编辑会话: {} ({})", fileName, session.id());
        return new VpkEditSessionInfo(session.id(), fileName, true, null, 0);
    }

    @Override
    public VpkTextFile readEditText(String sessionId, String entryPath) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            requireTextPath(entryPath);
            Path overlay = session.overlay(entryPath);
            if (overlay != null) {
                long total = Files.size(overlay);
                if (total > MAX_EDIT_BYTES) {
                    throw new IllegalArgumentException("文件超过 8MB，暂不支持在编辑器内修改");
                }
                byte[] data = Files.readAllBytes(overlay);
                return VpkTextCodec.decode(entryPath, decryptIfNuc(entryPath, data), false, total);
            }
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
                long total = VpkArchive.totalSize(entry);
                if (total > MAX_EDIT_BYTES) {
                    throw new IllegalArgumentException("文件超过 8MB，暂不支持在编辑器内修改");
                }
                byte[] data = archive.read(entry);
                return VpkTextCodec.decode(entry.path(), decryptIfNuc(entry.path(), data), false, total);
            }
        }
    }

    @Override
    public VpkFileData readEditFile(String sessionId, String entryPath, int maxBytes) throws IOException {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("读取上限必须大于 0");
        }
        int limit = Math.min(maxBytes, MAX_PREVIEW_BYTES);
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            Path overlay = session.overlay(entryPath);
            if (overlay != null) {
                long total = Files.size(overlay);
                byte[] data;
                try (InputStream input = Files.newInputStream(overlay)) {
                    data = input.readNBytes(limit);
                }
                return new VpkFileData(entryPath, data, total, data.length < total);
            }
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
                long total = VpkArchive.totalSize(entry);
                byte[] data = archive.read(entry, limit);
                return new VpkFileData(entry.path(), data, total, data.length < total);
            }
        }
    }

    @Override
    public VpkVtfPreview readEditVtf(String sessionId, String entryPath) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            Path overlay = session.overlay(entryPath);
            if (overlay != null) {
                long total = Files.size(overlay);
                if (total > MAX_PREVIEW_BYTES) {
                    throw new IllegalArgumentException("贴图超过 32MB，暂不支持预览");
                }
                return VpkVtfDecoder.decode(entryPath, Files.readAllBytes(overlay));
            }
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
                long total = VpkArchive.totalSize(entry);
                if (total > MAX_PREVIEW_BYTES) {
                    throw new IllegalArgumentException("贴图超过 32MB，暂不支持预览");
                }
                return VpkVtfDecoder.decode(entry.path(), archive.read(entry));
            }
        }
    }

    @Override
    public VpkPcfPreview readEditPcf(String sessionId, String entryPath) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            Path overlay = session.overlay(entryPath);
            if (overlay != null) {
                long total = Files.size(overlay);
                if (total > MAX_PREVIEW_BYTES) {
                    throw new IllegalArgumentException("粒子文件超过 32MB，暂不支持预览");
                }
                return VpkPcfDecoder.decode(entryPath, Files.readAllBytes(overlay));
            }
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
                long total = VpkArchive.totalSize(entry);
                if (total > MAX_PREVIEW_BYTES) {
                    throw new IllegalArgumentException("粒子文件超过 32MB，暂不支持预览");
                }
                return VpkPcfDecoder.decode(entry.path(), archive.read(entry));
            }
        }
    }

    @Override
    public VpkBspPreview readEditBsp(String sessionId, String entryPath) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            Path overlay = session.overlay(entryPath);
            if (overlay != null) {
                long total = Files.size(overlay);
                return VpkBspDecoder.decode(entryPath, total,
                        (offset, length) -> readFileRange(overlay, offset, length));
            }
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
                long total = VpkArchive.totalSize(entry);
                return VpkBspDecoder.decode(entry.path(), total,
                        (offset, length) -> archive.readRange(entry, offset, length));
            }
        }
    }

    @Override
    public VpkNavPreview readEditNav(String sessionId, String entryPath) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            Path overlay = session.overlay(entryPath);
            if (overlay != null) {
                long total = Files.size(overlay);
                if (total > MAX_PREVIEW_BYTES) {
                    throw new IllegalArgumentException("导航网格文件超过 32MB，暂不支持预览");
                }
                return VpkNavDecoder.decode(entryPath, Files.readAllBytes(overlay));
            }
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
                long total = VpkArchive.totalSize(entry);
                if (total > MAX_PREVIEW_BYTES) {
                    throw new IllegalArgumentException("导航网格文件超过 32MB，暂不支持预览");
                }
                return VpkNavDecoder.decode(entry.path(), archive.read(entry));
            }
        }
    }

    /** 读取工作区文件指定范围字节，供大文件预览按需读取 */
    private byte[] readFileRange(Path file, long offset, int length) throws IOException {
        if (offset < 0 || length < 0) {
            throw new IllegalArgumentException("读取范围不能为负数");
        }
        long total = Files.size(file);
        if (offset >= total || length == 0) {
            return new byte[0];
        }
        int actual = (int) Math.min(length, total - offset);
        byte[] data = new byte[actual];
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            raf.seek(offset);
            raf.readFully(data);
        }
        return data;
    }

    @Override
    public VpkModelPreview readEditModel(String sessionId, String entryPath) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            return decodeSession(session, entryPath).preview();
        }
    }

    @Override
    public byte[] readEditModelMesh(String sessionId, String entryPath) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            return VpkModelMeshCodec.encode(decodeSession(session, entryPath));
        }
    }

    @Override
    public VpkVtfPreview readEditModelTexture(String sessionId, String entryPath) throws IOException {
        requireVtfPath(entryPath);
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            byte[] data = VpkSources.chain(
                    VpkSources.session(session, MAX_PREVIEW_BYTES),
                    materialLibrary.source(session.source())).read(entryPath);
            if (data == null) {
                throw new IllegalArgumentException("贴图不存在：" + entryPath);
            }
            return VpkVtfDecoder.decode(entryPath, data);
        }
    }

    @Override
    public VpkPhyInfo readEditPhy(String sessionId, String entryPath) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            Path overlay = session.overlay(entryPath);
            if (overlay != null) {
                long total = Files.size(overlay);
                if (total > MAX_PREVIEW_BYTES) {
                    throw new IllegalArgumentException("物理碰撞文件超过 32MB，暂不支持预览");
                }
                return VpkPhyDecoder.decode(entryPath, Files.readAllBytes(overlay));
            }
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
                long total = VpkArchive.totalSize(entry);
                if (total > MAX_PREVIEW_BYTES) {
                    throw new IllegalArgumentException("物理碰撞文件超过 32MB，暂不支持预览");
                }
                byte[] data = archive.read(entry);
                return VpkPhyDecoder.decode(entry.path(), data);
            }
        }
    }

    @Override
    public VpkEditFileInfo writeEditText(String sessionId, String entryPath,
                                         String content, String encoding, String newline) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            requireTextPath(entryPath);
            String canonicalPath;
            boolean encryptNuc = false;
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
                canonicalPath = entry.path();
                if (VpkNucCodec.isNuc(canonicalPath)) {
                    encryptNuc = shouldEncryptNuc(session, archive, entry);
                }
            }
            byte[] data = VpkTextCodec.encode(content, encoding, newline);
            if (data.length > MAX_EDIT_BYTES) {
                throw new IllegalArgumentException("修改后的文件超过 8MB，暂不支持保存");
            }
            if (encryptNuc) {
                // .nuc 工作区文件始终保持密文形态，提交重建时直接写回原 VPK
                data = VpkNucCodec.encrypt(data);
            }
            long size = session.put(canonicalPath, data);
            return new VpkEditFileInfo(canonicalPath, size, session.dirtyCount());
        }
    }

    @Override
    public String exportNut(Path vpkPath, String sessionId, String entryPath, String targetPath)
            throws IOException {
        if (!VpkNucCodec.isNuc(entryPath)) {
            throw new IllegalArgumentException("只有 .nuc 脚本可以导出为 .nut");
        }
        Path target = requireNutTarget(targetPath);
        byte[] plain = decryptIfNuc(entryPath, readForExport(vpkPath, sessionId, entryPath));
        try {
            Files.write(target, plain);
        } catch (IOException e) {
            throw new IOException("写入 .nut 文件失败：" + e.getMessage(), e);
        }
        return target.toAbsolutePath().toString();
    }

    @Override
    public String exportObj(Path vpkPath, String sessionId, String entryPath, String targetPath)
            throws IOException {
        Path target = requireObjTarget(targetPath);
        VpkModelDecoder.Result result;
        if (sessionId != null && !sessionId.isBlank()) {
            VpkEditSession session = requireSession(sessionId);
            synchronized (session) {
                session.touch();
                result = decodeSession(session, entryPath);
            }
        } else {
            try (VpkArchive archive = VpkArchive.open(vpkPath)) {
                result = decode(archive, vpkPath, entryPath);
            }
        }
        VpkModelObjWriter.write(result, target);
        return target.toAbsolutePath().toString();
    }

    /** 校验 OBJ 导出目标：必须是 .obj 文件且所在目录已存在 */
    private Path requireObjTarget(String targetPath) {
        if (targetPath == null || targetPath.isBlank()) {
            throw new IllegalArgumentException("导出路径不能为空");
        }
        Path target = Paths.get(targetPath.trim());
        String fileName = target.getFileName() == null ? "" : target.getFileName().toString();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.obj())) {
            throw new IllegalArgumentException("只支持导出为 .obj 文件");
        }
        Path parent = target.toAbsolutePath().getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IllegalStateException("目标目录不存在：" + parent);
        }
        return target;
    }

    /** 校验导出目标：必须是 .nut 文件且所在目录已存在 */
    private Path requireNutTarget(String targetPath) {
        if (targetPath == null || targetPath.isBlank()) {
            throw new IllegalArgumentException("导出路径不能为空");
        }
        Path target = Paths.get(targetPath.trim());
        String fileName = target.getFileName() == null ? "" : target.getFileName().toString();
        if (!VpkNucCodec.isNut(fileName)) {
            throw new IllegalArgumentException("只支持导出为 .nut 文件");
        }
        Path parent = target.toAbsolutePath().getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IllegalStateException("目标目录不存在：" + parent);
        }
        return target;
    }

    /**
     * 读取导出用的原始字节：有编辑会话且该条目已改过时取工作区版本（可能是密文），
     * 否则从 VPK 归档读取。
     */
    private byte[] readForExport(Path vpkPath, String sessionId, String entryPath) throws IOException {
        if (sessionId != null && !sessionId.isBlank()) {
            VpkEditSession session = requireSession(sessionId);
            synchronized (session) {
                session.touch();
                Path overlay = session.overlay(entryPath);
                if (overlay != null) {
                    if (Files.size(overlay) > MAX_EDIT_BYTES) {
                        throw new IllegalArgumentException("文件超过 8MB，暂不支持导出");
                    }
                    return Files.readAllBytes(overlay);
                }
                try (VpkArchive archive = VpkArchive.open(session.source())) {
                    return readFullForExport(archive, entryPath);
                }
            }
        }
        try (VpkArchive archive = VpkArchive.open(vpkPath)) {
            return readFullForExport(archive, entryPath);
        }
    }

    private byte[] readFullForExport(VpkArchive archive, String entryPath) throws IOException {
        VpkArchive.Entry entry = requireEmbedded(archive, entryPath);
        long total = VpkArchive.totalSize(entry);
        if (total > MAX_EDIT_BYTES) {
            throw new IllegalArgumentException("文件超过 8MB，暂不支持导出");
        }
        return archive.read(entry);
    }

    /** .nuc 文本读取前自动解密；明文 .nuc 或非 .nuc 原样返回 */
    private static byte[] decryptIfNuc(String path, byte[] data) {
        if (!VpkNucCodec.isNuc(path) || !VpkNucCodec.isEncrypted(data)) {
            return data;
        }
        return VpkNucCodec.decrypt(data);
    }

    /**
     * 判断 .nuc 写回工作区时是否要加密：原条目是密文就继续保持密文；
     * 明文 .nuc（作者把 .nut 直接改名）保持明文；既不像文本也解不出文本的按密文处理。
     */
    private boolean shouldEncryptNuc(VpkEditSession session, VpkArchive archive, VpkArchive.Entry entry)
            throws IOException {
        byte[] probe;
        Path overlay = session.overlay(entry.path());
        if (overlay != null) {
            try (InputStream input = Files.newInputStream(overlay)) {
                probe = input.readNBytes(NUC_PROBE_BYTES);
            }
        } else {
            long total = VpkArchive.totalSize(entry);
            probe = archive.read(entry, (int) Math.min(total, NUC_PROBE_BYTES));
        }
        if (VpkNucCodec.isEncrypted(probe)) {
            return true;
        }
        return !VpkNucCodec.looksLikeText(probe);
    }

    @Override
    public VpkEditFileInfo replaceEditFile(String sessionId, String entryPath,
                                           InputStream input, long size) throws IOException {
        if (input == null) {
            throw new IllegalArgumentException("上传内容不能为空");
        }
        if (size > MAX_REPLACE_BYTES) {
            throw new IllegalArgumentException("文件超过 " + (MAX_REPLACE_BYTES / 1024 / 1024)
                    + "MB，暂不支持替换");
        }
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            String canonicalPath;
            try (VpkArchive archive = VpkArchive.open(session.source())) {
                // 只允许替换已有且内嵌的条目；新增文件和外部卷属于后续范围。
                canonicalPath = requireEmbedded(archive, entryPath).path();
            }
            long written = session.putStream(canonicalPath, input, MAX_REPLACE_BYTES);
            return new VpkEditFileInfo(canonicalPath, written, session.dirtyCount());
        }
    }

    @Override
    public VpkCommitResult commit(String sessionId) throws IOException {
        VpkEditSession session = requireSession(sessionId);
        synchronized (session) {
            session.touch();
            if (session.dirtyCount() == 0) {
                throw new IllegalArgumentException("当前没有需要保存的修改");
            }
            Path source = session.source();
            Path parent = source.getParent();
            if (parent == null || !Files.isDirectory(parent)) {
                throw new IllegalArgumentException("VPK 所在目录不可用：" + source);
            }
            String baseName = source.getFileName() == null ? "mod.vpk" : source.getFileName().toString();
            Path temp = Files.createTempFile(parent, "." + baseName + ".", ".tmp");
            String backupPath = null;
            try {
                VpkRewriter.Result result = VpkRewriter.rewrite(source, session.dirtySnapshot(), temp);
                Path backup = uniqueBackupPath(source);
                Files.copy(source, backup);
                backupPath = backup.toString();
                replace(temp, source);
                sessions.remove(session.id());
                try {
                    session.delete();
                } catch (IOException e) {
                    log.warn("删除 VPK 编辑会话临时目录失败: {}", session.id(), e);
                }
                log.info("VPK 保存完成: {} ({} 个文件, 覆盖 {} 个, {} 字节)",
                        source, result.fileCount(), result.dirtyCount(), result.sizeBytes());
                return new VpkCommitResult(session.fileName(), result.fileCount(),
                        result.dirtyCount(), result.sizeBytes(), backupPath);
            } catch (IOException | RuntimeException e) {
                Files.deleteIfExists(temp);
                throw e;
            }
        }
    }

    @Override
    public java.nio.file.Path getEditSessionSourcePath(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        VpkEditSession session = sessions.get(sessionId);
        return session == null ? null : session.source();
    }

    @Override
    public void cancel(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        VpkEditSession session = sessions.remove(sessionId);
        if (session == null) {
            return;
        }
        try {
            session.delete();
        } catch (IOException e) {
            log.warn("删除 VPK 编辑会话临时目录失败: {}", sessionId, e);
        }
    }

    /**
     * 生成不覆盖已有文件的备份路径：优先 {@code 原文件名.bak}，
     * 已存在时追加时间戳，避免把用户上一次的备份直接覆盖掉。
     */
    private Path uniqueBackupPath(Path source) {
        String baseName = source.getFileName() == null ? "mod.vpk" : source.getFileName().toString();
        Path candidate = source.resolveSibling(baseName + ".bak");
        if (!Files.exists(candidate)) {
            return candidate;
        }
        String stamp = LocalDateTime.now().format(BACKUP_STAMP);
        candidate = source.resolveSibling(baseName + ".bak-" + stamp);
        int suffix = 2;
        while (Files.exists(candidate)) {
            candidate = source.resolveSibling(baseName + ".bak-" + stamp + "-" + suffix);
            suffix++;
        }
        return candidate;
    }

    private void replace(Path temp, Path source) throws IOException {
        try {
            Files.move(temp, source, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, source, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private VpkEditSession requireSession(String sessionId) {
        VpkEditSession session = sessionId == null ? null : sessions.get(sessionId);
        if (session == null) {
            throw new IllegalArgumentException("编辑会话不存在或已过期");
        }
        return session;
    }

    private VpkArchive.Entry requireEmbedded(VpkArchive archive, String entryPath) {
        if (entryPath == null || entryPath.isBlank()) {
            throw new IllegalArgumentException("VPK 内部路径不能为空");
        }
        VpkArchive.Entry entry = archive.findByPath(entryPath);
        if (entry == null) {
            throw new IllegalArgumentException("VPK 内不存在文件：" + entryPath);
        }
        if (!VpkArchive.isEmbedded(entry)) {
            throw new IllegalArgumentException("外部卷条目暂不支持读取：" + entry.path());
        }
        return entry;
    }

    private void requireTextPath(String entryPath) {
        if (!VpkContentTypes.isText(entryPath)) {
            throw new IllegalArgumentException("该文件不是支持的文本格式，暂不能编辑");
        }
    }

    private String editBlockedReason(int version, boolean external) {
        if (version != 1) {
            return "当前只支持编辑 VPK v1，v" + version + " 请先只读浏览";
        }
        if (external) {
            return "当前只支持编辑单卷 VPK，外部卷（xxx_001.vpk）请先只读浏览";
        }
        return null;
    }

    private void cleanupExpired() {
        long now = System.currentTimeMillis();
        for (VpkEditSession session : sessions.values()) {
            if (now - session.lastAccess() <= SESSION_TTL_MS) {
                continue;
            }
            if (sessions.remove(session.id(), session)) {
                try {
                    session.delete();
                } catch (IOException e) {
                    log.warn("清理过期 VPK 编辑会话失败: {}", session.id(), e);
                }
            }
        }
    }
}