package net.kick.bis.domain.spray.service;

/*
 * 文件职责：喷漆制作的核心实现，图片 → 居中裁剪缩放 → RGBA → VTF 7.1 + VMT，导出或打包成 addons 下的 VPK。
 * 所属层：领域服务层（domain.spray），被 SprayController 调用。
 * 关键依赖：java.awt / javax.imageio、本地 VpkToolService（打包）、VtfEncoder。
 * 数据流：本地图片 → BufferedImage → VtfEncoder 字节 → 写入目标目录或临时目录后 pack 成 VPK。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.spray.model.valobj.SprayExportResult;
import net.kick.bis.domain.spray.model.valobj.SprayInstallResult;
import net.kick.bis.domain.spray.model.valobj.SprayPreview;
import net.kick.bis.domain.spray.service.support.VtfEncoder;
import net.kick.bis.domain.vpk.service.IVpkService;
import net.kick.bis.types.common.FileTypeConstants;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 工具箱：喷漆制作。
 *
 * <p>读取本地图片 → 居中裁剪为正方形 → 缩放 → 生成 VTF（RGBA8888）与 VMT，
 * 可导出到文件夹，或打包成 addons 下的 VPK。
 *
 * <p>生命周期：Spring 单例（@Component），构造器注入 VpkToolService。
 * 线程安全：本类无可变字段；每次调用使用局部 BufferedImage 与独立临时目录，可并发。
 * AWT 的 ImageIO/Graphics2D 在无头环境下也能工作，但依赖 JVM 的 java.desktop 模块。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class SprayService implements ISprayService {

    private static final long MAX_IMAGE_BYTES = 25L * 1024 * 1024;
    private static final Set<Integer> ALLOWED_SIZES = Set.of(64, 128, 256, 512, 1024);
    private static final String LOGO_DIR = "materials/vgui/logos/custom";

    @Autowired
    private IVpkService vpkService;

    /**
     * 生成喷漆预览（原始图片的 base64 data URL）。
     *
     * @param sourcePath 本地图片路径
     * @return 文件名、data URL 与原始宽高
     * @throws IllegalArgumentException 路径为空/文件不存在/不是图片/超过 25MB
     * @throws IOException 读取文件失败
     * 副作用：只读图片；整张图片与 base64 都会驻留内存
     */
    @Override
    public SprayPreview preview(String sourcePath) throws IOException {
        Path path = requireImagePath(sourcePath);
        long size = Files.size(path);
        if (size > MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("图片超过 25MB，无法预览");
        }
        BufferedImage image = readImage(path);
        String mime = guessMimeType(path);
        String base64 = Base64.getEncoder().encodeToString(Files.readAllBytes(path));
        return SprayPreview.builder()
                .name(path.getFileName().toString())
                .dataUrl("data:" + mime + ";base64," + base64)
                .width(image.getWidth())
                .height(image.getHeight())
                .build();
    }

    /**
     * 生成 VTF/VMT 并导出到目标文件夹，文件重名时自动追加序号。
     *
     * @param sourcePath 本地图片路径
     * @param size       输出边长，仅支持 64/128/256/512/1024
     * @param name       纹理名（非法字符替换为下划线）
     * @param targetDir  已存在的导出目录
     * @return 输出目录、最终文件名与 .vtf/.vmt 路径
     * @throws IllegalArgumentException 图片/尺寸/目录/名称不合法
     * @throws IOException 读取图片或写文件失败
     * 副作用：在 targetDir 写入两个文件（不覆盖同名文件）
     */
    @Override
    public SprayExportResult export(String sourcePath, int size, String name, String targetDir) throws IOException {
        Path source = requireImagePath(sourcePath);
        int outputSize = requireSize(size);
        String baseName = sanitizeName(name);
        Path target = requireDirectory(targetDir, "导出目录");

        byte[] vtf = buildVtf(source, outputSize);
        String vmt = buildVmt(baseName);

        String fileName = uniqueBaseName(target, baseName);
        Path vtfPath = target.resolve(fileName + FileTypeConstants.vtf());
        Path vmtPath = target.resolve(fileName + FileTypeConstants.vmt());
        Files.write(vtfPath, vtf);
        Files.writeString(vmtPath, vmt, StandardCharsets.UTF_8);

        log.info("喷漆导出完成: {} -> {}", source, vtfPath);
        return SprayExportResult.builder()
                .outputDir(target.toString())
                .fileName(fileName)
                .vtfPath(vtfPath.toString())
                .vmtPath(vmtPath.toString())
                .build();
    }

    /**
     * 把喷漆写入临时目录的 logos 路径，再打包成 addons 下的 VPK，结束后清理临时目录。
     *
     * @param sourcePath  本地图片路径
     * @param size        输出边长（64/128/256/512/1024）
     * @param name        纹理名
     * @param packageName VPK 基础名，空则沿用纹理名
     * @param addonDir    addons 根目录（必须已存在）
     * @return 包名、VPK 输出路径与文件计数
     * @throws IllegalArgumentException 图片/尺寸/目录/名称不合法
     * @throws IOException 图片读写、打包或临时目录操作失败
     * 副作用：创建并删除系统临时目录；在 addonDir 生成 VPK
     */
    @Override
    public SprayInstallResult install(String sourcePath, int size, String name,
                                      String packageName, String addonDir) throws IOException {
        Path source = requireImagePath(sourcePath);
        int outputSize = requireSize(size);
        String textureName = sanitizeName(name);
        String packageBase = sanitizeName(StringUtils.defaultIfBlank(packageName, textureName));
        Path addons = requireDirectory(addonDir, "addons 目录");

        byte[] vtf = buildVtf(source, outputSize);
        String vmt = buildVmt(textureName);

        Path tempRoot = Files.createTempDirectory("l4d2-spray-");
        try {
            // VPK 内部路径必须是 materials/vgui/logos/custom，L4D2 喷漆只会从该目录读取
            Path logoDir = tempRoot.resolve(LOGO_DIR);
            Files.createDirectories(logoDir);
            Files.write(logoDir.resolve(textureName + FileTypeConstants.vtf()), vtf);
            Files.writeString(logoDir.resolve(textureName + FileTypeConstants.vmt()), vmt, StandardCharsets.UTF_8);

            var packed = vpkService.pack(tempRoot.toString(), addons.toString(), packageBase);
            log.info("喷漆安装完成: {} -> {}", source, packed.getOutputPath());
            return SprayInstallResult.builder()
                    .packageName(packageBase)
                    .outputPath(packed.getOutputPath())
                    .totalFiles(packed.getTotalFiles())
                    .packedFiles(packed.getPackedFiles())
                    .build();
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    // ==================== 内部实现 ====================

    /** 裁剪缩放图片后转成 RGBA 数组，再编码为正方形 VTF */
    private byte[] buildVtf(Path source, int size) throws IOException {
        BufferedImage image = readImage(source);
        BufferedImage scaled = cropAndScale(image, size);
        int[] pixels = scaled.getRGB(0, 0, size, size, null, 0, size);
        byte[] rgba = new byte[size * size * 4];
        for (int i = 0; i < pixels.length; i++) {
            int argb = pixels[i];
            int offset = i * 4;
            rgba[offset] = (byte) ((argb >> 16) & 0xFF);
            rgba[offset + 1] = (byte) ((argb >> 8) & 0xFF);
            rgba[offset + 2] = (byte) (argb & 0xFF);
            rgba[offset + 3] = (byte) ((argb >> 24) & 0xFF);
        }
        return VtfEncoder.encodeRgba(size, size, rgba);
    }

    private BufferedImage readImage(Path path) throws IOException {
        BufferedImage image = ImageIO.read(path.toFile());
        if (image == null) {
            throw new IllegalArgumentException("不支持的图片格式，请使用 PNG / JPG / BMP / GIF");
        }
        return image;
    }

    /** 居中裁剪为正方形后缩放，保留透明通道 */
    private BufferedImage cropAndScale(BufferedImage source, int size) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int sx = (source.getWidth() - side) / 2;
        int sy = (source.getHeight() - side) / 2;

        BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = scaled.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, size, size, sx, sy, sx + side, sy + side, null);
        } finally {
            graphics.dispose();
        }
        return scaled;
    }

    private String buildVmt(String textureName) {
        return "\"UnlitGeneric\"\n"
                + "{\n"
                + "    \"$basetexture\" \"vgui/logos/custom/" + textureName + "\"\n"
                + "    \"$translucent\" 1\n"
                + "    \"$vertexalpha\" 1\n"
                + "    \"$ignorez\" 1\n"
                + "}\n";
    }

    private Path requireImagePath(String sourcePath) {
        String text = StringUtils.trimToEmpty(sourcePath);
        if (text.isEmpty()) {
            throw new IllegalArgumentException("请先选择图片");
        }
        Path path = Paths.get(text);
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("图片不存在：" + text);
        }
        return path;
    }

    private Path requireDirectory(String value, String label) {
        String text = StringUtils.trimToEmpty(value);
        if (text.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        Path path = Paths.get(text);
        if (!Files.isDirectory(path)) {
            throw new IllegalArgumentException(label + "不是有效文件夹：" + text);
        }
        return path;
    }

    private int requireSize(int size) {
        if (!ALLOWED_SIZES.contains(size)) {
            throw new IllegalArgumentException("尺寸只支持 64 / 128 / 256 / 512 / 1024");
        }
        return size;
    }

    // TODO(重构): 文件名清洗规则在本类、VpkToolService.sanitizeName 与 workshop 下载的 buildFilename 中各自实现且规则不同（本类仅保留 A-Za-z0-9_-，VPK 工具替换 Windows 非法字符），容易出现同一输入在不同入口得到不同文件名；建议收敛为统一工具。
    private String sanitizeName(String value) {
        String text = StringUtils.trimToEmpty(value).replaceAll("[^A-Za-z0-9_-]", "_");
        text = text.replaceAll("_+", "_");
        if (text.isEmpty()) {
            text = "spray";
        }
        return text.length() > 64 ? text.substring(0, 64) : text;
    }

    private String uniqueBaseName(Path directory, String baseName) {
        for (int i = 0; i < 10000; i++) {
            String candidate = i == 0 ? baseName : baseName + "(" + i + ")";
            if (!Files.exists(directory.resolve(candidate + FileTypeConstants.vtf()))
                    && !Files.exists(directory.resolve(candidate + FileTypeConstants.vmt()))) {
                return candidate;
            }
        }
        return baseName + "_" + System.currentTimeMillis();
    }

    private String guessMimeType(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(FileTypeConstants.png())) return "image/png";
        if (name.endsWith(FileTypeConstants.jpg()) || name.endsWith(FileTypeConstants.jpeg())) return "image/jpeg";
        if (name.endsWith(FileTypeConstants.gif())) return "image/gif";
        if (name.endsWith(FileTypeConstants.bmp())) return "image/bmp";
        try {
            String probed = Files.probeContentType(path);
            return StringUtils.defaultIfBlank(probed, "application/octet-stream");
        } catch (IOException e) {
            return "application/octet-stream";
        }
    }

    private void deleteRecursively(Path root) {
        try (Stream<Path> stream = Files.walk(root)) {
            List<Path> paths = stream.sorted(Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 临时目录清理失败不影响结果
                }
            }
        } catch (IOException e) {
            log.warn("清理临时喷漆目录失败: {}", root, e);
        }
    }
}
