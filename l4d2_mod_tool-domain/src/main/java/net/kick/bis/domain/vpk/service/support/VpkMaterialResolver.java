package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：按模型贴图名查找并解析 Source 材质文件（.vmt），得到基础贴图路径与着色参数。
 * 所属领域：vpk。
 * 关键依赖：同包 KeyValuesParser 与 VpkModelDecoder.Source。
 * 边界：只解析材质文本，不读取贴图像素；单个材质解析失败时返回“材质缺失”，不中断整个模型的解码。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkModelMaterial;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Source 材质（.vmt）查找与解析。
 *
 * <p>查找顺序：VPK 内的材质统一放在 materials/ 目录下，所以依次尝试
 * {@code materials/<贴图目录>/<贴图名>.vmt}（按 MDL 记录的目录顺序）与 {@code materials/<贴图名>.vmt}。
 *
 * <p>解析内容：{@code $basetexture}（基础贴图）、{@code $color2 / $color}（颜色乘数）、
 * {@code $translucent / $alphatest}（透明方式）；支持 {@code patch} 材质通过 {@code include} 引入的另一个材质。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkMaterialResolver {

    /** 材质文件存在且贴图可以读取 */
    public static final String STATUS_READY = "ready";
    /** 找不到材质文件 */
    public static final String STATUS_VMT_MISSING = "vmt-missing";
    /** 材质文件存在，但基础贴图找不到或材质里没有写基础贴图 */
    public static final String STATUS_VTF_MISSING = "vtf-missing";

    private static final String MATERIALS_PREFIX = "materials/";
    private static final String VTF_SUFFIX = ".vtf";
    private static final Pattern NUMBER = Pattern.compile("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?");

    private VpkMaterialResolver() {
    }

    /** 解析后的材质 */
    public static final class Material {

        private final String vmtPath;
        private final String texturePath;
        private final float tintR;
        private final float tintG;
        private final float tintB;
        private final boolean translucent;
        private final boolean alphaTest;

        Material(String vmtPath, String texturePath, float tintR, float tintG, float tintB,
                 boolean translucent, boolean alphaTest) {
            this.vmtPath = vmtPath;
            this.texturePath = texturePath;
            this.tintR = tintR;
            this.tintG = tintG;
            this.tintB = tintB;
            this.translucent = translucent;
            this.alphaTest = alphaTest;
        }

        /** @return 材质文件的 VPK 内部路径 */
        public String vmtPath() {
            return vmtPath;
        }

        /** @return 基础贴图的 VPK 内部路径；材质里没有写时为 null */
        public String texturePath() {
            return texturePath;
        }

        /** @return 颜色乘数 R 分量 */
        public float tintR() {
            return tintR;
        }

        /** @return 颜色乘数 G 分量 */
        public float tintG() {
            return tintG;
        }

        /** @return 颜色乘数 B 分量 */
        public float tintB() {
            return tintB;
        }

        /** @return 是否半透明 */
        public boolean translucent() {
            return translucent;
        }

        /** @return 是否 alpha 测试 */
        public boolean alphaTest() {
            return alphaTest;
        }
    }

    /**
     * 按贴图名查找材质并解析。
     *
     * @param index  贴图下标
     * @param name   MDL 内记录的贴图名
     * @param dirs   MDL 内记录的贴图目录
     * @param source 材质来源
     * @return 材质信息；找不到材质或解析失败时 status 标明原因，texturePath 为 null
     */
    public static VpkModelMaterial resolve(int index, String name, List<String> dirs,
                                           VpkModelDecoder.Source source) throws IOException {
        Material material = find(name, dirs, source);
        if (material == null) {
            return new VpkModelMaterial(index, name, null, null, STATUS_VMT_MISSING, null, 1f, 1f, 1f, false, false);
        }
        String textureSource = material.texturePath() == null ? null : source.origin(material.texturePath());
        String status = textureSource == null ? STATUS_VTF_MISSING : STATUS_READY;
        return new VpkModelMaterial(index, name, material.vmtPath(), material.texturePath(), status, textureSource,
                material.tintR(), material.tintG(), material.tintB(), material.translucent(), material.alphaTest());
    }

    /**
     * 解析指定路径的材质文件（供贴图接口使用）。
     *
     * @param vmtPath 材质文件路径
     * @param source  材质来源（patch 材质会沿着 include 继续查找）
     * @return 材质信息；文件不存在返回 null，内容无法解析时 texturePath 为 null
     */
    public static Material load(String vmtPath, VpkModelDecoder.Source source) throws IOException {
        byte[] data = source.read(vmtPath);
        return data == null ? null : parse(normalizeVmt(vmtPath), data, source, 0);
    }

    private static Material find(String name, List<String> dirs, VpkModelDecoder.Source source) throws IOException {
        List<String> candidates = new ArrayList<>(dirs.size() + 1);
        for (String dir : dirs) {
            String normalized = dir.replace('\\', '/').trim();
            while (normalized.endsWith("/")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            candidates.add(MATERIALS_PREFIX + (normalized.isEmpty() ? "" : normalized + "/") + name + ".vmt");
        }
        candidates.add(MATERIALS_PREFIX + name + ".vmt");
        for (String candidate : candidates) {
            byte[] data = source.read(candidate);
            if (data != null) {
                return parse(candidate, data, source, 0);
            }
        }
        return null;
    }

    /** depth 用于限制 patch 材质 include 的嵌套层数 */
    private static Material parse(String vmtPath, byte[] data, VpkModelDecoder.Source source, int depth)
            throws IOException {
        KeyValuesParser.Node root = KeyValuesParser.parse(data);
        for (KeyValuesParser.Node shader : root.children()) {
            KeyValuesParser.Node replace = shader.child("replace");
            String base = firstValue(replace, "$basetexture");
            if (base == null) {
                base = firstValue(shader, "$basetexture");
            }
            float tintR = 1f;
            float tintG = 1f;
            float tintB = 1f;
            boolean translucent = flag(shader, "$translucent");
            boolean alphaTest = flag(shader, "$alphatest");

            KeyValuesParser.Node include = shader.child("include");
            if (include != null && include.value() != null && depth < 2) {
                // patch 材质：自身没写的参数沿用 include 指向的材质
                Material parent = load(include.value(), source);
                if (parent != null) {
                    if (base == null) {
                        base = parent.texturePath();
                    }
                    tintR = parent.tintR();
                    tintG = parent.tintG();
                    tintB = parent.tintB();
                    translucent = parent.translucent();
                    alphaTest = parent.alphaTest();
                }
            }

            String tint = firstValue(replace, "$color2");
            if (tint == null) {
                tint = firstValue(shader, "$color2");
            }
            if (tint == null) {
                tint = firstValue(replace, "$color");
            }
            if (tint == null) {
                tint = firstValue(shader, "$color");
            }
            if (tint != null) {
                float[] rgb = parseTriple(tint);
                if (rgb != null) {
                    tintR = rgb[0];
                    tintG = rgb[1];
                    tintB = rgb[2];
                }
            }
            return new Material(vmtPath, base == null ? null : normalizeTexture(base), tintR, tintG, tintB,
                    translucent, alphaTest);
        }
        return new Material(vmtPath, null, 1f, 1f, 1f, false, false);
    }

    private static String firstValue(KeyValuesParser.Node block, String key) {
        if (block == null) {
            return null;
        }
        KeyValuesParser.Node node = block.child(key);
        return node == null || node.value() == null || node.value().isBlank() ? null : node.value();
    }

    private static boolean flag(KeyValuesParser.Node block, String key) {
        String value = firstValue(block, key);
        return value != null && !"0".equals(value.trim());
    }

    /** 解析 "[0.5 0.6 0.7]" 或 "{ 1 1 1 }" 形式的三分量颜色 */
    private static float[] parseTriple(String value) {
        Matcher matcher = NUMBER.matcher(value);
        float[] rgb = new float[3];
        int found = 0;
        while (matcher.find() && found < 3) {
            try {
                rgb[found++] = Float.parseFloat(matcher.group());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return found == 3 ? rgb : null;
    }

    /** 材质路径补全 materials/ 前缀与 .vmt 后缀 */
    static String normalizeVmt(String path) {
        String normalized = path.replace('\\', '/').trim();
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (!normalized.toLowerCase(Locale.ROOT).startsWith(MATERIALS_PREFIX)) {
            normalized = MATERIALS_PREFIX + normalized;
        }
        if (!normalized.toLowerCase(Locale.ROOT).endsWith(".vmt")) {
            normalized = normalized + ".vmt";
        }
        return normalized;
    }

    /** 贴图路径补全 materials/ 前缀与 .vtf 后缀 */
    static String normalizeTexture(String path) {
        String normalized = path.replace('\\', '/').trim();
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (!normalized.toLowerCase(Locale.ROOT).startsWith(MATERIALS_PREFIX)) {
            normalized = MATERIALS_PREFIX + normalized;
        }
        if (!normalized.toLowerCase(Locale.ROOT).endsWith(VTF_SUFFIX)) {
            normalized = normalized + VTF_SUFFIX;
        }
        return normalized;
    }
}
