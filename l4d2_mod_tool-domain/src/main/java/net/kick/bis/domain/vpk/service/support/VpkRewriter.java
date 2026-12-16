package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：把编辑会话中的脏文件应用回 VPK，流式重建为新的 v1 单卷归档。
 * 所属领域：vpk。
 * 关键依赖：VpkArchive（读取原条目）、JDK CRC32。
 * 数据流：原 VPK 条目 + 工作区覆盖文件 → 新 header/tree/数据块 → 调用方原子替换原文件。
 * 边界：只支持 v1 且无外部卷的 VPK；v2/多卷在服务层直接拒绝编辑。
 */

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * VPK v1 重建器。
 *
 * <p>VPK 不是 ZIP：条目数据按 offset 连续存放，目录树在文件尾部。修改一个文件后
 * 长度变化会牵动后续所有 offset，因此保存时统一重建，而不是原地改字节。
 *
 * <p>内存策略：目录树与 CRC 元数据在内存中构建，文件正文始终流式复制；
 * 不会把整个 VPK 或所有条目读入内存。
 *
 * <p>共享数据：VPK 允许不同条目指向同一段数据（常见于重复贴图/音频）。
 * 重建时按原 offset 分组，同一组只复制一次，避免保存一个小文本就把归档放大数倍。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：方法内状态均为局部变量，可并发处理不同 VPK。
 */
public final class VpkRewriter {

    private static final int MAGIC = 0x55AA1234;
    private static final int VERSION_V1 = 1;
    private static final int ARCHIVE_INDEX_EMBEDDED = 0x7FFF;
    private static final long UINT32_MAX = 0xFFFFFFFFL;
    private static final int BUFFER_SIZE = 1024 * 1024;

    private VpkRewriter() {
    }

    /** 重建结果：文件数、实际覆盖文件数、新文件大小 */
    public record Result(int fileCount, int dirtyCount, long sizeBytes) {
    }

    /**
     * 重建 VPK。
     *
     * @param source   原 VPK
     * @param overlays 内部路径 → 工作区文件；键忽略大小写
     * @param output   输出临时文件（不能与 source 相同）
     * @return 重建统计
     * @throws IOException              读取/写出失败
     * @throws IllegalArgumentException 非 v1、存在外部卷、覆盖路径不存在或超出 4GB 偏移
     * 副作用：写 output；不修改 source。
     */
    public static Result rewrite(Path source, Map<String, Path> overlays, Path output) throws IOException {
        if (source == null || output == null) {
            throw new IllegalArgumentException("VPK 源文件与输出文件不能为空");
        }
        if (source.toAbsolutePath().normalize().equals(output.toAbsolutePath().normalize())) {
            throw new IllegalArgumentException("输出文件不能覆盖源 VPK");
        }
        if (overlays == null || overlays.isEmpty()) {
            throw new IllegalArgumentException("没有需要保存的修改");
        }

        try (VpkArchive archive = VpkArchive.open(source)) {
            if (archive.version() != VERSION_V1) {
                throw new IllegalArgumentException("当前只支持编辑 VPK v1，v2 请先只读浏览");
            }
            List<VpkArchive.Entry> sourceEntries = archive.entries();
            for (VpkArchive.Entry entry : sourceEntries) {
                if (!VpkArchive.isEmbedded(entry)) {
                    throw new IllegalArgumentException("当前只支持编辑单卷 VPK，外部卷条目：" + entry.path());
                }
            }

            List<RewriteEntry> entries = new ArrayList<>(sourceEntries.size());
            int applied = 0;
            for (VpkArchive.Entry entry : sourceEntries) {
                Path overlay = overlays.get(entry.path());
                long crc = overlay == null ? entry.crc32() : crc32(overlay);
                long bodyLength = overlay == null ? entry.length() : Files.size(overlay);
                byte[] preload = overlay == null ? entry.preload() : new byte[0];
                if (overlay != null) {
                    applied++;
                }
                entries.add(new RewriteEntry(entry, split(entry.path()), overlay, crc, preload, bodyLength));
            }
            if (applied != overlays.size()) {
                throw new IllegalArgumentException("编辑会话中存在 VPK 里不存在的条目");
            }

            entries.sort(Comparator
                    .comparing((RewriteEntry e) -> e.part.ext, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(e -> e.part.dir, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(e -> e.part.base, String.CASE_INSENSITIVE_ORDER));

            // 把未修改条目按原数据 offset 分组：同一段数据在输出里只写一次，
            // 但目录树里每个文件仍保留自己的长度与 preload，语义不变。
            Map<Long, DataBlock> sourceBlocks = new HashMap<>();
            List<DataBlock> blocks = new ArrayList<>();
            for (RewriteEntry entry : entries) {
                if (entry.overlay != null) {
                    DataBlock block = new DataBlock(entry.source, entry.overlay, entry.bodyLength);
                    blocks.add(block);
                    entry.block = block;
                    continue;
                }
                DataBlock block = sourceBlocks.get(entry.source.offset());
                if (block == null) {
                    block = new DataBlock(entry.source, null, entry.bodyLength);
                    sourceBlocks.put(entry.source.offset(), block);
                    blocks.add(block);
                } else {
                    // 同一 offset 下可能有多个长度不同的条目；写最长的公共数据块即可。
                    block.length = Math.max(block.length, entry.bodyLength);
                }
                entry.block = block;
            }

            long dataSize = 0L;
            for (RewriteEntry entry : entries) {
                DataBlock block = entry.block;
                if (block.newOffset >= 0) {
                    continue;
                }
                if (block.length > UINT32_MAX || dataSize + block.length > UINT32_MAX) {
                    throw new IllegalArgumentException("重建后数据区超过 VPK v1 的 4GB 偏移限制");
                }
                block.newOffset = dataSize;
                dataSize += block.length;
            }

            ByteArrayOutputStream tree = new ByteArrayOutputStream();
            int index = 0;
            while (index < entries.size()) {
                String ext = entries.get(index).part.ext;
                writeCString(tree, ext);
                while (index < entries.size() && entries.get(index).part.ext.equalsIgnoreCase(ext)) {
                    String dir = entries.get(index).part.dir;
                    writeCString(tree, dir);
                    while (index < entries.size()
                            && entries.get(index).part.ext.equalsIgnoreCase(ext)
                            && entries.get(index).part.dir.equalsIgnoreCase(dir)) {
                        RewriteEntry entry = entries.get(index);
                        writeCString(tree, entry.part.base);
                        writeEntry(tree, entry.crc, entry.preload.length, entry.block.newOffset, entry.bodyLength);
                        if (entry.preload.length > 0) {
                            tree.write(entry.preload, 0, entry.preload.length);
                        }
                        index++;
                    }
                    tree.write(0);
                }
                tree.write(0);
            }
            tree.write(0);

            blocks.sort(Comparator.comparingLong(block -> block.newOffset));
            try (FileOutputStream file = new FileOutputStream(output.toFile());
                 OutputStream out = new BufferedOutputStream(file, BUFFER_SIZE)) {
                writeLe32(out, MAGIC);
                writeLe32(out, VERSION_V1);
                writeLe32(out, tree.size());
                tree.writeTo(out);
                long written = 0L;
                for (DataBlock block : blocks) {
                    if (block.length <= 0) {
                        continue;
                    }
                    if (block.newOffset != written) {
                        throw new IllegalStateException("VPK 数据偏移分配不一致");
                    }
                    if (block.overlay != null) {
                        Files.copy(block.overlay, out);
                    } else {
                        archive.copyDataTo(block.source, out, block.length);
                    }
                    written += block.length;
                }
                if (written != dataSize) {
                    throw new IllegalStateException("VPK 数据区写入长度与目录树不一致");
                }
                out.flush();
                file.getFD().sync();
            }
            return new Result(entries.size(), applied, Files.size(output));
        }
    }

    private static SplitPath split(String path) {
        String normalized = path.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        String dir = slash >= 0 ? normalized.substring(0, slash) : "";
        String name = slash >= 0 ? normalized.substring(slash + 1) : normalized;
        int dot = name.lastIndexOf('.');
        String ext = dot >= 0 ? name.substring(dot + 1) : "";
        String base = dot >= 0 ? name.substring(0, dot) : name;
        // Valve 约定：根目录 / 无扩展名用单个空格表示，空字符串会让目录树提前结束
        return new SplitPath(
                dir.isEmpty() ? " " : dir,
                ext.isEmpty() ? " " : ext,
                base.isEmpty() ? " " : base);
    }

    private static long crc32(Path file) throws IOException {
        CRC32 crc = new CRC32();
        byte[] buffer = new byte[BUFFER_SIZE];
        try (var input = Files.newInputStream(file)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                crc.update(buffer, 0, read);
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        return crc.getValue();
    }

    private static void writeEntry(ByteArrayOutputStream tree, long crc, int preloadLength,
                                   long offset, long length) {
        writeLe32(tree, crc);
        writeLe16(tree, preloadLength);
        writeLe16(tree, ARCHIVE_INDEX_EMBEDDED);
        writeLe32(tree, offset);
        writeLe32(tree, length);
        writeLe16(tree, 0xFFFF);
    }

    private static void writeCString(ByteArrayOutputStream out, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.write(bytes, 0, bytes.length);
        out.write(0);
    }

    private static void writeLe16(OutputStream out, long value) {
        try {
            out.write((int) (value & 0xFF));
            out.write((int) ((value >> 8) & 0xFF));
        } catch (IOException e) {
            throw new IllegalStateException("写入 VPK 目录失败", e);
        }
    }

    private static void writeLe32(OutputStream out, long value) {
        try {
            out.write((int) (value & 0xFF));
            out.write((int) ((value >> 8) & 0xFF));
            out.write((int) ((value >> 16) & 0xFF));
            out.write((int) ((value >> 24) & 0xFF));
        } catch (IOException e) {
            throw new IllegalStateException("写入 VPK 目录失败", e);
        }
    }

    private static void writeLe16(ByteArrayOutputStream out, long value) {
        out.write((int) (value & 0xFF));
        out.write((int) ((value >> 8) & 0xFF));
    }

    private static void writeLe32(ByteArrayOutputStream out, long value) {
        out.write((int) (value & 0xFF));
        out.write((int) ((value >> 8) & 0xFF));
        out.write((int) ((value >> 16) & 0xFF));
        out.write((int) ((value >> 24) & 0xFF));
    }

    private record SplitPath(String dir, String ext, String base) {
    }

    private static final class RewriteEntry {
        private final VpkArchive.Entry source;
        private final SplitPath part;
        private final Path overlay;
        private final long crc;
        private final byte[] preload;
        private final long bodyLength;
        private DataBlock block;

        private RewriteEntry(VpkArchive.Entry source, SplitPath part, Path overlay,
                             long crc, byte[] preload, long bodyLength) {
            this.source = source;
            this.part = part;
            this.overlay = overlay;
            this.crc = crc;
            this.preload = preload;
            this.bodyLength = bodyLength;
        }
    }

    private static final class DataBlock {
        private final VpkArchive.Entry source;
        private final Path overlay;
        private long length;
        private long newOffset = -1L;

        private DataBlock(VpkArchive.Entry source, Path overlay, long length) {
            this.source = source;
            this.overlay = overlay;
            this.length = length;
        }
    }
}