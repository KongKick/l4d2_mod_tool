package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：低层 VPK 归档读取——校验文件头、解析目录树、按条目读出字节数据。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：仅 JDK（RandomAccessFile），不依赖 Spring。
 * 被谁调用：同包 VpkParser（parse / index）；trigger 层不直接使用。
 * 数据来源/去向：只读本地 .vpk 文件，不写文件。
 * 结构说明：每次 open 持有一个 RandomAccessFile 句柄，调用方必须用 try-with-resources 关闭。
 */

import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.StrConstants;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * VPK（Valve Pak）归档读取器
 *
 * 文件格式（小端序）：
 * <pre>
 * uint32 magic = 0x55AA1234
 * uint32 version
 * uint32 treeSize
 * [仅 v2] uint32 fileDataSectionSize / archiveMd5SectionSize / otherMd5SectionSize / signatureSectionSize（共 28 字节头）
 * 目录树 treeSize 字节：ext -> dir -> name 三层，空字符串表示该层结束
 *   每文件条目 18 字节：crc(4) + preload(2) + archiveIndex(2) + offset(4) + length(4) + 终止符(2)
 *   条目后紧跟 preload 字节的内联数据
 * </pre>
 *
 * 数据位置：archiveIndex == 0x7FFF 时数据在本文件数据段（dataSectionStart + offset），
 * 否则在外部归档 xxx_NNN.vpk 中（Mod 场景极少见，读取时返回 null 由调用方跳过）
 *
 * <p>职责边界：只管容器格式（头/目录树/数据段），不理解 Mod 业务语义。
 * <p>生命周期：通过 {@link #open(Path)} 按需创建，非 Spring Bean，用完必须 close。
 * <p>线程安全：否——RandomAccessFile 文件指针由 seek 共享，不可多线程并发 read。
 * <p>可变状态：raf 的文件指针随 seek 改变；entries 在 open 时一次性构建，之后只读。
 */
public final class VpkArchive implements Closeable {

    private static final int MAGIC = 0x55AA1234;
    private static final int V1_HEADER_SIZE = 12;
    private static final int V2_HEADER_SIZE = 28;
    private static final int ENTRY_FIXED_SIZE = 18;
    private static final int ARCHIVE_INDEX_EMBEDDED = 0x7FFF;
    private static final int MAX_TREE_SIZE = 64 * 1024 * 1024;

    /** 单个文件条目：内部路径 + 数据定位信息 + 内联 preload 数据 */
    public record Entry(String path, int archiveIndex, long offset, int length, byte[] preload) {
    }

    private final RandomAccessFile raf;
    private final int version;
    private final long dataSectionStart;
    private final List<Entry> entries;

    private VpkArchive(RandomAccessFile raf, int version, long dataSectionStart, List<Entry> entries) {
        this.raf = raf;
        this.version = version;
        this.dataSectionStart = dataSectionStart;
        this.entries = entries;
    }

    /** 打开 VPK：校验魔数与版本，解析目录树并记录数据段起始偏移 */
    public static VpkArchive open(Path file) throws IOException {
        RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r");
        boolean success = false;
        try {
            int magic = readIntLE(raf);
            if (magic != MAGIC) {
                throw new IOException("不是有效的 VPK 文件（魔数不匹配）");
            }
            int version = readIntLE(raf);
            if (version < 1 || version > 2) {
                throw new IOException("不支持的 VPK 版本: " + version);
            }
            int treeSize = readIntLE(raf);
            if (treeSize <= 0 || treeSize > MAX_TREE_SIZE) {
                throw new IOException("VPK 目录树大小异常: " + treeSize);
            }
            int headerSize = version == 2 ? V2_HEADER_SIZE : V1_HEADER_SIZE;
            byte[] tree = new byte[treeSize];
            raf.seek(headerSize);
            raf.readFully(tree);
            List<Entry> entries = parseTree(tree);
            VpkArchive archive = new VpkArchive(raf, version, (long) headerSize + treeSize, entries);
            success = true;
            return archive;
        } finally {
            if (!success) {
                raf.close();
            }
        }
    }

    /** @return VPK 格式版本（1 或 2） */
    public int version() {
        return version;
    }

    /** @return open 时解析出的目录树条目列表（只读视图语义，调用方不应修改） */
    public List<Entry> entries() {
        return entries;
    }

    /**
     * 按内部路径后缀查找第一个条目（如 addoninfo.txt），不区分大小写。
     *
     * @param suffix 路径后缀，如 "addoninfo.txt"
     * @return 第一个匹配条目；没有匹配时返回 null
     */
    public Entry findByPathEnding(String suffix) {
        String lowerSuffix = suffix.toLowerCase(Locale.ROOT);
        for (Entry entry : entries) {
            if (entry.path().toLowerCase(Locale.ROOT).endsWith(lowerSuffix)) {
                return entry;
            }
        }
        return null;
    }

    /**
     * 按内部完整路径精确查找条目（如 scripts/weapon_pistol_magnum.txt），不区分大小写。
     *
     * <p>冲突检测返回的是小写路径，而 VPK 目录树保留原始大小写，
     * 预览时用本方法按忽略大小写匹配，并返回原始条目用于展示与读取。
     *
     * @param path VPK 内部相对路径，允许使用 / 或 \
     * @return 匹配条目；路径为空或没有匹配时返回 null
     */
    public Entry findByPath(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        String normalized = path.replace('\\', '/').trim().toLowerCase(Locale.ROOT);
        for (Entry entry : entries) {
            if (entry.path().replace('\\', '/').toLowerCase(Locale.ROOT).equals(normalized)) {
                return entry;
            }
        }
        return null;
    }

    /**
     * 读取条目内容（preload 内联数据 + 数据段内容拼接后返回）。
     *
     * @param entry 目录树中的条目
     * @return 完整字节内容；外部归档（archiveIndex 非 0x7FFF）返回 null
     * @throws IOException 读取文件失败（文件被截断/移动）时抛出
     * 副作用：改变 raf 文件指针并读取磁盘，不修改文件。
     */
    public byte[] read(Entry entry) throws IOException {
        if (entry.archiveIndex() != ARCHIVE_INDEX_EMBEDDED) {
            return null;
        }
        byte[] body = new byte[entry.length()];
        if (body.length > 0) {
            raf.seek(dataSectionStart + entry.offset());
            raf.readFully(body);
        }
        byte[] preload = entry.preload();
        if (preload.length == 0) {
            return body;
        }
        byte[] all = new byte[preload.length + body.length];
        System.arraycopy(preload, 0, all, 0, preload.length);
        System.arraycopy(body, 0, all, preload.length, body.length);
        return all;
    }

    /** 关闭底层文件句柄；重复关闭无额外操作。 */
    @Override
    public void close() throws IOException {
        raf.close();
    }

    // ==================== 目录树解析 ====================

    private static List<Entry> parseTree(byte[] tree) throws IOException {
        List<Entry> entries = new ArrayList<>();
        int i = 0;
        try {
            while (true) {
                int extLen = cStringLength(tree, i);
                if (extLen == 0) {
                    return entries; // 空扩展名 = 目录树结束
                }
                String ext = segment(tree, i, extLen);
                i += extLen + 1;

                while (true) {
                    int dirLen = cStringLength(tree, i);
                    if (dirLen == 0) {
                        i += 1;
                        break;
                    }
                    String dir = segment(tree, i, dirLen);
                    i += dirLen + 1;

                    while (true) {
                        int nameLen = cStringLength(tree, i);
                        if (nameLen == 0) {
                            i += 1;
                            break;
                        }
                        String name = segment(tree, i, nameLen);
                        i += nameLen + 1;

                        int entryStart = i;
                        // 条目固定区 18 字节：crc(4) 之后依次 preloadLen(2)、archiveIndex(2)、offset(4)、length(4)；
                        // 固定区后紧跟 preloadLen 字节的内联数据（已内嵌在目录树里，无需再读数据段）
                        int preloadLen = u16(tree, entryStart + 4);
                        int archiveIndex = u16(tree, entryStart + 6);
                        long offset = u32(tree, entryStart + 8);
                        int length = (int) u32(tree, entryStart + 12);
                        byte[] preload = new byte[preloadLen];
                        if (preloadLen > 0) {
                            System.arraycopy(tree, entryStart + ENTRY_FIXED_SIZE, preload, 0, preloadLen);
                        }
                        i += ENTRY_FIXED_SIZE + preloadLen;

                        entries.add(new Entry(buildFullPath(dir, name, ext), archiveIndex, offset, length, preload));
                    }
                }
            }
        } catch (ArrayIndexOutOfBoundsException e) {
            throw new IOException("VPK 目录树解析越界，文件可能已损坏", e);
        }
    }

    private static String buildFullPath(String dir, String name, String ext) {
        // Valve 约定：根目录的 dir、无扩展名的 ext 都可能写成单个空格，归一化为空
        String normalizedDir = dir.isBlank() ? "" : dir.replace(StrConstants.BACKSLASH, StrConstants.SLASH);
        String fileName = normalizedDir.isEmpty() ? name : normalizedDir + "/" + name;
        String full = ext.isBlank() ? fileName : fileName + "." + ext;
        return full.replace(StrConstants.BACKSLASH, StrConstants.SLASH);
    }

    private static int cStringLength(byte[] data, int offset) {
        int i = offset;
        while (i < data.length && data[i] != 0) {
            i++;
        }
        if (i >= data.length) {
            throw new ArrayIndexOutOfBoundsException("字符串未找到终止符");
        }
        return i - offset;
    }

    private static String segment(byte[] data, int offset, int len) {
        return new String(data, offset, len, StandardCharsets.UTF_8);
    }

    private static int u16(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static long u32(byte[] data, int offset) {
        return (data[offset] & 0xFFL)
                | ((data[offset + 1] & 0xFFL) << 8)
                | ((data[offset + 2] & 0xFFL) << 16)
                | ((data[offset + 3] & 0xFFL) << 24);
    }

    private static int readIntLE(RandomAccessFile raf) throws IOException {
        return Integer.reverseBytes(raf.readInt());
    }
}
