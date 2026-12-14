package net.kick.bis.domain.vpk.service;

/*
 * 文件职责：单文件 VPK 的解包与打包（固定输出 v1 格式），供工具箱与喷漆安装复用。
 * 所属层：领域服务层（domain.vpk）。
 * 关键依赖：领域层 VpkArchive（解包读取条目）、java.util.zip.CRC32（打包计算校验）。
 * 数据流：解包：VPK → 目标目录下新建同名文件夹；打包：源目录递归 → ext/dir/name 目录树 + 顺序数据块 → 单文件 .vpk。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkUnpackResult;
import net.kick.bis.domain.vpk.service.support.VpkArchive;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.common.StrConstants;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/**
 * 工具箱：单文件 VPK 解包 / 打包。
 *
 * <p>打包固定输出 v1 单文件 VPK；目录树按 ext -> dir -> name 分组并排序。
 *
 * <p>生命周期：Spring 单例（@Component），无可变字段。
 * 线程安全：单次调用内所有状态为局部变量；但「同名时追加序号」依赖创建前的存在性检查，
 * 多线程写同一输出目录仍可能竞争（后创建者抛异常/覆盖失败）。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class VpkService implements IVpkService {

    private static final int MAGIC = 0x55AA1234;
    private static final int VERSION_V1 = 1;
    private static final int ARCHIVE_INDEX_EMBEDDED = 0x7FFF;
    private static final long UINT32_MAX = 0xFFFFFFFFL;

    // ==================== 解包 ====================

    /**
     * 解包单文件 VPK 到目标目录下的同名新建文件夹，外部归档条目跳过不报错。
     *
     * @param vpkPath    源 .vpk 路径
     * @param targetRoot 已存在的目标根目录
     * @return 新建目录路径与 total/extracted/skipped 计数
     * @throws IllegalArgumentException 路径为空、扩展名不符、源/目标不存在
     * @throws IOException 读取归档或写文件失败
     * 副作用：在 targetRoot 下创建新目录并写出全部条目（拦截绝对路径与 .. 穿越）
     */
    @Override
    public VpkUnpackResult unpack(String vpkPath, String targetRoot) throws IOException {
        String source = StringUtils.trimToEmpty(vpkPath);
        String root = StringUtils.trimToEmpty(targetRoot);
        if (source.isEmpty()) {
            throw new IllegalArgumentException("VPK 文件路径不能为空");
        }
        if (root.isEmpty()) {
            throw new IllegalArgumentException("解包目标位置不能为空");
        }
        if (!source.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())) {
            throw new IllegalArgumentException("请选择 .vpk 文件");
        }
        Path vpk = Paths.get(source);
        if (!Files.isRegularFile(vpk)) {
            throw new IllegalArgumentException("VPK 文件不存在：" + source);
        }
        Path targetRootPath = Paths.get(root);
        if (!Files.isDirectory(targetRootPath)) {
            throw new IllegalArgumentException("解包目标位置不是有效文件夹：" + root);
        }

        int total;
        int extracted = 0;
        int skipped = 0;
        Path outputDir;
        try (VpkArchive archive = VpkArchive.open(vpk)) {
            outputDir = createUniqueDirectory(targetRootPath, stripExtension(vpk.getFileName().toString()));
            total = archive.entries().size();
            for (VpkArchive.Entry entry : archive.entries()) {
                byte[] data = archive.read(entry);
                if (data == null) {
                    // 外部归档（xxx_001.vpk）不在单文件里，跳过
                    skipped++;
                    continue;
                }
                Path target = safeResolve(outputDir, entry.path());
                Path parent = target.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.write(target, data);
                extracted++;
            }
        }
        log.info("VPK 解包完成: {} -> {} ({}/{})", vpk, outputDir, extracted, total);
        return VpkUnpackResult.builder()
                .sourcePath(vpk.toString())
                .outputDir(outputDir.toString())
                .totalFiles(total)
                .extractedFiles(extracted)
                .skippedFiles(skipped)
                .build();
    }

    /** 将 VPK 内条目解析到输出目录，拦截绝对路径与 .. 路径穿越 */
    private Path safeResolve(Path outputDir, String entryName) {
        String name = StringUtils.trimToEmpty(entryName).replace(StrConstants.BACKSLASH, StrConstants.SLASH);
        if (name.isEmpty() || StrConstants.DOT.equals(name)) {
            throw new IllegalArgumentException("VPK 内存在空文件路径");
        }
        if (name.startsWith(StrConstants.SLASH) || name.matches("^[A-Za-z]:.*")) {
            throw new IllegalArgumentException("VPK 内存在非法绝对路径：" + entryName);
        }
        Path resolved = outputDir.resolve(name).normalize();
        if (!resolved.startsWith(outputDir)) {
            throw new IllegalArgumentException("VPK 内存在路径穿越文件：" + entryName);
        }
        return resolved;
    }

    /** 依次尝试 base、base(1)、base(2)… 直到创建成功，避免覆盖已有目录 */
    private Path createUniqueDirectory(Path parent, String baseName) throws IOException {
        String base = sanitizeName(baseName);
        if (base.isEmpty()) {
            base = "vpk_unpacked";
        }
        for (int i = 0; i < 10000; i++) {
            String name = i == 0 ? base : base + "(" + i + ")";
            Path candidate = parent.resolve(name);
            try {
                Files.createDirectory(candidate);
                return candidate;
            } catch (java.nio.file.FileAlreadyExistsException ignored) {
                // 换下一个名称
            }
        }
        throw new IOException("无法创建输出目录：同名目录过多");
    }

    // ==================== 打包 ====================

    /**
     * 递归收集目录内文件，构建 v1 VPK 目录树并顺序写入数据块。
     *
     * @param sourceDir  已存在的源目录
     * @param outputDir  已存在的输出目录
     * @param outputName 输出文件名（不含扩展名），空则用源目录名
     * @return 输出路径与文件计数
     * @throws IllegalArgumentException 目录为空/不存在、文件超过 v1 的 4GB 偏移限制
     * @throws IOException 读文件或写输出失败（失败时会删除半成品 .vpk）
     * 副作用：在 outputDir 生成 .vpk 文件（同名时追加序号）
     */
    @Override
    public VpkPackResult pack(String sourceDir, String outputDir, String outputName) throws IOException {
        String source = StringUtils.trimToEmpty(sourceDir);
        String output = StringUtils.trimToEmpty(outputDir);
        if (source.isEmpty()) {
            throw new IllegalArgumentException("打包目录不能为空");
        }
        if (output.isEmpty()) {
            throw new IllegalArgumentException("输出位置不能为空");
        }
        Path sourceRoot = Paths.get(source);
        if (!Files.isDirectory(sourceRoot)) {
            throw new IllegalArgumentException("打包目录不存在或不是文件夹：" + source);
        }
        Path outputRoot = Paths.get(output);
        if (!Files.isDirectory(outputRoot)) {
            throw new IllegalArgumentException("输出位置不存在或不是文件夹：" + output);
        }

        List<Path> files;
        try (Stream<Path> stream = Files.walk(sourceRoot)) {
            files = stream.filter(Files::isRegularFile).toList();
        }
        if (files.isEmpty()) {
            throw new IllegalArgumentException("打包目录为空，未发现可打包文件");
        }

        List<PackEntry> entries = new ArrayList<>(files.size());
        for (Path file : files) {
            String relative = sourceRoot.relativize(file).toString().replace(StrConstants.BACKSLASH, StrConstants.SLASH);
            PackEntry entry = new PackEntry();
            entry.file = file;
            splitPath(relative, entry);
            long[] crcAndSize = crc32AndSize(file);
            entry.crc = crcAndSize[0];
            entry.size = crcAndSize[1];
            entries.add(entry);
        }
        entries.sort(Comparator.comparing((PackEntry e) -> e.ext)
                .thenComparing(e -> e.dir)
                .thenComparing(e -> e.base));

        ByteArrayOutputStream tree = new ByteArrayOutputStream();
        long offset = 0L;
        int index = 0;
        while (index < entries.size()) {
            String ext = entries.get(index).ext;
            writeCString(tree, ext);
            while (index < entries.size() && entries.get(index).ext.equals(ext)) {
                String dir = entries.get(index).dir;
                writeCString(tree, dir);
                while (index < entries.size()
                        && entries.get(index).ext.equals(ext)
                        && entries.get(index).dir.equals(dir)) {
                    PackEntry entry = entries.get(index);
                    if (entry.size > UINT32_MAX || offset + entry.size > UINT32_MAX) {
                        throw new IllegalArgumentException("文件过大，超出 VPK v1 的 4GB 偏移限制：" + entry.file);
                    }
                    writeCString(tree, entry.base);
                    writeEntry(tree, entry, offset);
                    offset += entry.size;
                    index++;
                }
                tree.write(0); // 目录内文件名列表结束
            }
            tree.write(0); // 该扩展名的目录列表结束
        }
        tree.write(0); // 扩展名列表结束

        String baseName = StringUtils.defaultIfBlank(sanitizeName(outputName),
                sanitizeName(sourceRoot.getFileName() == null ? "" : sourceRoot.getFileName().toString()));
        if (baseName.isEmpty()) {
            baseName = "vpk_packed";
        }
        Path outputPath = createUniqueFile(outputRoot, baseName);

        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(outputPath), 1024 * 1024)) {
            writeLe32(out, MAGIC);
            writeLe32(out, VERSION_V1);
            writeLe32(out, tree.size());
            tree.writeTo(out);
            for (PackEntry entry : entries) {
                Files.copy(entry.file, out);
            }
        } catch (IOException e) {
            Files.deleteIfExists(outputPath);
            throw e;
        }

        log.info("VPK 打包完成: {} -> {} ({} 个文件)", sourceRoot, outputPath, entries.size());
        return VpkPackResult.builder()
                .sourceDir(sourceRoot.toString())
                .outputPath(outputPath.toString())
                .totalFiles(entries.size())
                .packedFiles(entries.size())
                .build();
    }

    private void splitPath(String relative, PackEntry entry) {
        int slash = relative.lastIndexOf(StrConstants.SLASH);
        String dir = slash >= 0 ? relative.substring(0, slash) : "";
        String fileName = slash >= 0 ? relative.substring(slash + 1) : relative;
        int dot = fileName.lastIndexOf('.');
        String ext = dot >= 0 ? fileName.substring(dot + 1) : "";
        String base = dot >= 0 ? fileName.substring(0, dot) : fileName;
        // VPK 规范用单个空格表示「根目录 / 无扩展名」，不能写空字符串，否则目录树提前结束
        entry.dir = dir.isEmpty() ? StrConstants.SPACE : dir;
        entry.ext = ext.isEmpty() ? StrConstants.SPACE : ext;
        entry.base = StringUtils.defaultIfEmpty(base, StrConstants.SPACE);
    }

    private long[] crc32AndSize(Path file) throws IOException {
        CRC32 crc = new CRC32();
        long size = 0L;
        byte[] buffer = new byte[1024 * 1024];
        try (InputStream input = Files.newInputStream(file)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                crc.update(buffer, 0, read);
                size += read;
            }
        }
        return new long[]{crc.getValue(), size};
    }

    private void writeEntry(ByteArrayOutputStream tree, PackEntry entry, long offset) {
        writeLe32(tree, entry.crc);
        writeLe16(tree, 0); // preload 长度
        writeLe16(tree, ARCHIVE_INDEX_EMBEDDED);
        writeLe32(tree, offset);
        writeLe32(tree, entry.size);
        // 数据块列表结束符固定是 0xFFFF，不能写 0
        writeLe16(tree, 0xFFFF);
    }

    private Path createUniqueFile(Path parent, String baseName) throws IOException {
        for (int i = 0; i < 10000; i++) {
            String name = i == 0 ? baseName : baseName + "(" + i + ")";
            Path candidate = parent.resolve(name + FileTypeConstants.vpk());
            if (!Files.exists(candidate)) {
                return candidate;
            }
        }
        throw new IOException("无法创建输出文件：同名文件过多");
    }

    private void writeCString(ByteArrayOutputStream out, String value) {
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        out.write(bytes, 0, bytes.length);
        out.write(0);
    }

    private void writeLe16(OutputStream out, long value) {
        try {
            out.write((int) (value & 0xFF));
            out.write((int) ((value >> 8) & 0xFF));
        } catch (IOException e) {
            throw new IllegalStateException("写入 VPK 目录失败", e);
        }
    }

    private void writeLe32(OutputStream out, long value) {
        try {
            out.write((int) (value & 0xFF));
            out.write((int) ((value >> 8) & 0xFF));
            out.write((int) ((value >> 16) & 0xFF));
            out.write((int) ((value >> 24) & 0xFF));
        } catch (IOException e) {
            throw new IllegalStateException("写入 VPK 目录失败", e);
        }
    }

    private void writeLe16(ByteArrayOutputStream out, long value) {
        out.write((int) (value & 0xFF));
        out.write((int) ((value >> 8) & 0xFF));
    }

    private void writeLe32(ByteArrayOutputStream out, long value) {
        out.write((int) (value & 0xFF));
        out.write((int) ((value >> 8) & 0xFF));
        out.write((int) ((value >> 16) & 0xFF));
        out.write((int) ((value >> 24) & 0xFF));
    }

    private String stripExtension(String fileName) {
        int index = fileName.lastIndexOf(StrConstants.DOT);
        return index > 0 ? fileName.substring(0, index) : fileName;
    }

    /** 去掉 Windows 非法字符并裁掉结尾的点和空格 */
    private String sanitizeName(String value) {
        String text = StringUtils.trimToEmpty(value);
        if (text.isEmpty()) {
            return "";
        }
        text = text.replaceAll("[<>:\"/\\\\|?*]", StrConstants.UNDER_LINE);
        text = text.replaceAll("[. ]+$", StrConstants.EMPTY);
        return text.trim();
    }

    // TODO(重构): VPK 格式知识分散在本类（手写 v1 写入器）与领域层 VpkArchive/VpkParser（读取器）中，读写实现各自维护、容易格式漂移；建议把 VPK 编解码统一抽到领域层一个组件。
    private static class PackEntry {
        private Path file;
        private String dir;
        private String base;
        private String ext;
        private long crc;
        private long size;
    }
}
