package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：单次 VPK 编辑会话的写时复制工作区：只保存用户实际修改过的条目。
 * 所属领域：vpk。
 * 数据流：编辑某条目 → 该条目内容落到 tempDir 的哈希文件 → 提交时由 VpkRewriter 应用到重建输出。
 * 边界：不复制整个 VPK；未修改条目始终从原归档流式读取。
 */

import net.kick.bis.types.common.FileTypeConstants;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * VPK 编辑会话。
 *
 * <p>可变状态：dirtyFiles 记录「VPK 内部路径 → 工作区临时文件」，lastAccess 用于清理超时会话。
 * 线程安全：所有读写方法由 VpkContentService 在 session 对象上同步；本类自身不额外加锁。
 */
public final class VpkEditSession {

    private final String id;
    private final Path source;
    private final Path tempDir;
    private final Map<String, Path> dirtyFiles = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private long lastAccess = System.currentTimeMillis();

    private VpkEditSession(String id, Path source, Path tempDir) {
        this.id = id;
        this.source = source;
        this.tempDir = tempDir;
    }

    /**
     * 创建会话并建立独立临时目录。
     *
     * @param source 原 VPK 路径
     * @return 新会话
     * @throws IOException 临时目录创建失败
     * 副作用：在系统临时目录下创建会话目录。
     */
    public static VpkEditSession create(Path source) throws IOException {
        Path tempDir = Files.createTempDirectory("l4d2-vpk-edit-");
        return new VpkEditSession(UUID.randomUUID().toString(), source, tempDir);
    }

    public String id() {
        return id;
    }

    public Path source() {
        return source;
    }

    public String fileName() {
        return source.getFileName() == null ? "" : source.getFileName().toString();
    }

    public long lastAccess() {
        return lastAccess;
    }

    public void touch() {
        lastAccess = System.currentTimeMillis();
    }

    public int dirtyCount() {
        return dirtyFiles.size();
    }

    public boolean isDirty(String path) {
        return dirtyFiles.containsKey(path);
    }

    /** @return 当前脏文件快照；键忽略大小写，值指向会话临时目录 */
    public Map<String, Path> dirtySnapshot() {
        // 注意：TreeMap(Map) 会退回自然排序，必须显式保留不区分大小写的比较器，
        // 否则 VpkRewriter 用原始条目路径查覆盖文件时会因大小写不同而漏掉。
        Map<String, Path> snapshot = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        snapshot.putAll(dirtyFiles);
        return snapshot;
    }

    /**
     * 把编辑后的字节写入工作区；同一路径重复保存会覆盖旧临时文件。
     *
     * @param path 条目路径
     * @param data 新内容
     * @return 工作区文件大小
     * @throws IOException 写临时文件失败
     * 副作用：在会话临时目录创建/覆盖一个哈希命名文件。
     */
    public long put(String path, byte[] data) throws IOException {
        Path target = overlayPath(path);
        Files.write(target, data, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        dirtyFiles.put(path, target);
        touch();
        return Files.size(target);
    }

    /**
     * 把上传流写入工作区，用于任意二进制条目的导入替换。
     *
     * <p>先写同目录的 .part 临时文件，成功后才移动到正式 overlay 路径；
     * 上传中断或超过上限时删除半成品，不会留下可被提交的脏文件。
     *
     * @param path     条目路径
     * @param input    上传流；本方法不负责关闭调用方流
     * @param maxBytes 允许写入的最大字节数
     * @return 实际写入字节数
     * @throws IOException              写临时文件失败
     * @throws IllegalArgumentException 内容超过 maxBytes
     * 副作用：在会话临时目录创建 .part 文件并最终移动为哈希文件。
     */
    public long putStream(String path, InputStream input, long maxBytes) throws IOException {
        if (input == null) {
            throw new IllegalArgumentException("上传内容不能为空");
        }
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("上传大小上限必须大于 0");
        }
        Path target = overlayPath(path);
        Path part = Files.createTempFile(tempDir, "upload-", FileTypeConstants.part());
        long total = 0L;
        try {
            try (OutputStream output = Files.newOutputStream(part,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > maxBytes) {
                        throw new IllegalArgumentException("文件超过 " + (maxBytes / 1024 / 1024)
                                + "MB，暂不支持替换");
                    }
                    output.write(buffer, 0, read);
                }
            }
            try {
                Files.move(part, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException e) {
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
            }
            dirtyFiles.put(path, target);
            touch();
            return total;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(part);
            throw e;
        }
    }

    /** @return 工作区文件；该路径未修改时返回 null */
    public Path overlay(String path) {
        return dirtyFiles.get(path);
    }

    /** 删除整个会话临时目录；重复调用无额外操作。 */
    public void delete() throws IOException {
        if (!Files.exists(tempDir)) {
            return;
        }
        for (Path path : Files.walk(tempDir).sorted(Comparator.reverseOrder()).toList()) {
            Files.deleteIfExists(path);
        }
    }

    /**
     * 用路径哈希生成安全的临时文件名，避免 VPK 内的 ../ 或绝对路径逃出会话目录。
     */
    private Path overlayPath(String path) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(path.getBytes(StandardCharsets.UTF_8));
            return tempDir.resolve(HexFormat.of().formatHex(hash) + FileTypeConstants.bin());
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JDK 必选算法；这里只做兜底，不把路径直接拼到目录上
            return tempDir.resolve(UUID.randomUUID() + FileTypeConstants.bin());
        }
    }
}