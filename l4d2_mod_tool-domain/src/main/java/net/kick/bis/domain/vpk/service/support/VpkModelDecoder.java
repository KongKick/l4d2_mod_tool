package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：解析 Source 引擎模型三件套（.mdl 结构 + .vvd 顶点 + .vtx 索引），产出只读预览元信息与 LOD0 三角形列表。
 * 所属领域：vpk。
 * 关键依赖：仅 JDK 标准库与同包 VpkMaterialResolver，不依赖 Spring，保证 GraalVM native 可用。
 * 边界：只做内存字节解析；文件由调用方通过 Source 提供，本类不读盘、不写盘、不缓存。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkModelBone;
import net.kick.bis.domain.vpk.model.valobj.VpkModelMaterial;
import net.kick.bis.domain.vpk.model.valobj.VpkModelMesh;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPart;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;
import net.kick.bis.types.common.FileTypeConstants;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Source 模型（MDL/VVD/VTX）解码器。
 *
 * <p>格式要点（均通过本地 2362 个真实模型的全量校准确认，与网上常见资料不同的地方已注明）：
 * <ol>
 *   <li>MDL v49：Body 部件 16 字节，模型 148 字节（meshindex 相对模型自身），
 *       网格 116 字节（不是 24），骨骼 216 字节，贴图 64 字节，皮肤引用表每项是 u16（不是 int）。</li>
 *   <li>模型变体的顶点起点按 Body 部件/模型顺序累加得到，不使用 MDL 里存的 vertexoffset：
 *       实测不同编译器写出的单位不一致（有的按顶点序号，有的按 48 字节单位）。</li>
 *   <li>VVD v4：文件头 64 字节，顶点数据起点在偏移 56，每个顶点 48 字节：
 *       骨骼权重 3 个 float（12）+ 骨骼数 int（4）+ 位置（12）+ 法线（12）+ UV（8）。</li>
 *   <li>VTX v7：网格头 9 字节，strip group 头 25 字节，strip 头 27 字节
 *       （骨骼状态变更数只占 1 字节，所以不是 30 字节）。</li>
 *   <li>VTX 每个 strip group 的索引先指向本组的 9 字节 Vertex_t 数组，再经其中的 origMeshVertID（偏移 +4）
 *       映射到所属网格的顶点序号；不同编译器可能重排顶点（如部分枪械 Mod），不能把组内局部索引直接当网格顶点序号。</li>
 * </ol>
 *
 * <p>只取 LOD0（最高细节）。索引越界的三角形直接跳过并计数，不让个别损坏文件中断整个预览。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkModelDecoder {

    /** 单个模型文件（.mdl / .vvd / .vtx）允许读取的最大字节数 */
    public static final long MAX_FILE_BYTES = 96L * 1024 * 1024;
    private static final int MAX_BONES = 1000;
    private static final int MAX_SEQUENCES = 64;
    private static final int MAX_BODYPARTS = 256;
    private static final int MAX_MODELS_PER_BODYPART = 1024;
    private static final int MAX_MESHES = 4096;
    private static final int MAX_VERTICES = 4_000_000;
    private static final int MAX_TRIANGLES = 3_000_000;
    private static final int MAX_TEXTURES = 4096;
    private static final int MAX_STRIP_GROUPS = 4096;
    private static final int MAX_STRIPS = 4096;
    private static final int MAX_NAME_BYTES = 512;

    /** MDL 文件头需要读取到的最大偏移，小于它的文件视为无效 */
    private static final int MDL_MIN_BYTES = 240;
    private static final int MDL_CHECKSUM = 8;
    private static final int MDL_NAME = 12;
    private static final int MDL_FLAGS = 152;
    private static final int MDL_NUM_BONES = 156;
    private static final int MDL_BONE_INDEX = 160;
    private static final int MDL_NUM_SEQUENCES = 188;
    private static final int MDL_SEQUENCE_INDEX = 192;
    private static final int MDL_NUM_TEXTURES = 204;
    private static final int MDL_TEXTURE_INDEX = 208;
    private static final int MDL_NUM_TEXTURE_DIRS = 212;
    private static final int MDL_TEXTURE_DIR_INDEX = 216;
    private static final int MDL_NUM_SKIN_REF = 220;
    private static final int MDL_NUM_SKIN_FAMILIES = 224;
    private static final int MDL_SKIN_INDEX = 228;
    private static final int MDL_NUM_BODYPARTS = 232;
    private static final int MDL_BODYPART_INDEX = 236;

    /** MDL 内部结构长度与字段偏移 */
    private static final int BONE_BYTES = 216;
    private static final int BONE_NAME_INDEX = 0;
    private static final int BONE_PARENT = 4;
    private static final int BONE_POS = 32;
    private static final int BONE_QUAT = 44;
    private static final int SEQUENCE_BYTES = 212;
    private static final int TEXTURE_BYTES = 64;
    private static final int BODYPART_BYTES = 16;
    private static final int BODYPART_NUM_MODELS = 4;
    private static final int BODYPART_MODEL_INDEX = 12;
    private static final int MODEL_BYTES = 148;
    private static final int MODEL_NUM_MESHES = 72;
    private static final int MODEL_MESH_INDEX = 76;
    private static final int MODEL_NUM_VERTICES = 80;
    private static final int MESH_BYTES = 116;
    private static final int MESH_MATERIAL = 0;
    private static final int MESH_NUM_VERTICES = 8;
    private static final int MESH_VERTEX_OFFSET = 12;

    /** VVD 内部结构 */
    private static final int VVD_NUM_LOD_VERTICES = 16;
    private static final int VVD_VERTEX_DATA_START = 56;
    private static final int VVD_VERTEX_BYTES = 48;
    private static final int VVD_VERTEX_POS = 16;
    private static final int VVD_VERTEX_NORMAL = 28;
    private static final int VVD_VERTEX_UV = 40;

    /** VTX 内部结构 */
    private static final int VTX_NUM_LODS = 20;
    private static final int VTX_NUM_BODYPARTS = 28;
    private static final int VTX_BODYPART_INDEX = 32;
    private static final int VTX_MESH_BYTES = 9;
    private static final int VTX_STRIP_GROUP_BYTES = 25;
    private static final int VTX_STRIP_BYTES = 27;
    /** strip group 内 Vertex_t 为 9 字节（未按结构体对齐补到 10），origMeshVertID 在 +4 处的 u16 */
    private static final int VTX_GROUP_VERTEX_BYTES = 9;
    private static final int VTX_VERTEX_ORIG_ID = 4;
    private static final int STRIP_FLAG_TRILIST = 0x01;
    private static final int STRIP_FLAG_TRISTRIP = 0x02;

    private static final int MDL_MAGIC = 0x54534449;    // "IDST" 小端
    private static final int VVD_MAGIC = 0x56534449;    // "IDSV" 小端
    private static final int VTX_VERSION = 7;
    private static final int MDL_L4D2_VERSION = 49;

    private VpkModelDecoder() {
    }

    /**
     * 条目读取来源：当前 VPK，或优先读编辑会话工作区的来源。
     *
     * <p>实现必须不区分大小写匹配 VPK 内部路径。
     */
    public interface Source {

        /**
         * @param entryPath VPK 内部路径
         * @return 条目是否存在且可以读取
         */
        boolean exists(String entryPath) throws IOException;

        /**
         * @param entryPath VPK 内部路径
         * @return 完整字节；条目不存在时返回 null
         */
        byte[] read(String entryPath) throws IOException;

        /**
         * @param entryPath VPK 内部路径
         * @return 条目所在位置的说明文字（如“当前 VPK”），用于告知用户贴图来自哪里；条目不存在时返回 null
         */
        String origin(String entryPath) throws IOException;
    }

    /** 单个网格的三角形，以及它的顶点在 VVD 中的位置 */
    public static final class Geometry {

        private final VpkModelMesh mesh;
        /** 三角形顶点在所属网格内的下标，长度为三角形数 × 3 */
        private final int[] localIndices;
        /** 网格第 0 个顶点在 VVD 顶点数组中的下标 */
        private final int vertexBase;

        private Geometry(VpkModelMesh mesh, int[] localIndices, int vertexBase) {
            this.mesh = mesh;
            this.localIndices = localIndices;
            this.vertexBase = vertexBase;
        }

        /** @return 网格在二进制数据中的位置信息 */
        public VpkModelMesh mesh() {
            return mesh;
        }

        /** @return 三角形顶点在所属网格内的下标，长度为三角形数 × 3 */
        public int[] localIndices() {
            return localIndices;
        }

        /** @return 网格第 0 个顶点在 VVD 顶点数组中的下标 */
        public int vertexBase() {
            return vertexBase;
        }
    }

    /** 解码结果：预览元信息 + 生成网格二进制与 OBJ 所需的数据 */
    public static final class Result {

        private final VpkModelPreview preview;
        private final byte[] vvd;
        private final int vertexDataStart;
        private final List<Geometry> geometries;

        private Result(VpkModelPreview preview, byte[] vvd, int vertexDataStart, List<Geometry> geometries) {
            this.preview = preview;
            this.vvd = vvd;
            this.vertexDataStart = vertexDataStart;
            this.geometries = geometries;
        }

        /** @return 预览元信息；解析失败时 decodable=false */
        public VpkModelPreview preview() {
            return preview;
        }

        /** @return 解析是否成功 */
        public boolean decodable() {
            return preview.isDecodable();
        }

        /** @return 网格列表（按 Body 部件 / 模型 / 网格顺序）；解析失败时为空 */
        public List<Geometry> geometries() {
            return Collections.unmodifiableList(geometries);
        }

        /** @return VVD 顶点数据起始偏移 */
        public int vertexDataStart() {
            return vertexDataStart;
        }

        /** @return VVD 文件字节；解析失败时为空数组 */
        public byte[] vvd() {
            return vvd;
        }

        /** @return VVD 中某个顶点的字节偏移 */
        public int vertexOffset(int vvdVertexIndex) {
            return vertexDataStart + vvdVertexIndex * VVD_VERTEX_BYTES;
        }
    }

    /** 三角形收集器：把 strip 展开成三角形并过滤越界索引 */
    private static final class TriangleSink {

        private int[] local = new int[256];
        private int count;
        private int skipped;

        private void accept(int a, int b, int c, int meshVertices, int vvdBase, int vvdVertices) {
            if (!valid(a, meshVertices, vvdBase, vvdVertices) || !valid(b, meshVertices, vvdBase, vvdVertices)
                    || !valid(c, meshVertices, vvdBase, vvdVertices) || a == b || b == c || a == c) {
                skipped++;
                return;
            }
            if (count + 3 > local.length) {
                int[] grown = new int[Math.max(local.length * 2, count + 3)];
                System.arraycopy(local, 0, grown, 0, count);
                local = grown;
            }
            local[count++] = a;
            local[count++] = b;
            local[count++] = c;
        }

        private static boolean valid(int index, int meshVertices, int vvdBase, int vvdVertices) {
            // 索引相对网格编号，对应的 VVD 顶点必须落在该模型的顶点范围内
            return index >= 0 && index < meshVertices && vvdBase + index < vvdVertices;
        }

        private int[] triangles() {
            int[] out = new int[count];
            System.arraycopy(local, 0, out, 0, count);
            return out;
        }
    }

    /**
     * 解码模型三件套。
     *
     * @param path            用户点击的条目路径（.mdl / .vvd / .vtx 均可，内部统一换算成同名 .mdl）
     * @param modelSource     模型文件来源（限定当前 VPK 或编辑会话工作区）
     * @param materialSource  材质与贴图来源（可以比 modelSource 范围更大，例如包含同目录其他 VPK）
     * @return 解码结果；无法解析时 decodable=false 并给出原因，不抛异常
     */
    public static Result decode(String path, Source modelSource, Source materialSource) throws IOException {
        String mdlPath = toMdlPath(path);
        if (!modelSource.exists(mdlPath)) {
            return failed(mdlPath, mdlPath, null, null, 0, "VPK 内不存在模型文件：" + mdlPath);
        }
        byte[] mdl = modelSource.read(mdlPath);
        if (mdl == null) {
            return failed(mdlPath, mdlPath, null, null, 0, "读取模型文件失败：" + mdlPath);
        }
        try {
            return parse(mdlPath, mdl, modelSource, materialSource);
        } catch (RuntimeException ex) {
            String message = ex.getMessage();
            if (message == null || message.isBlank()) {
                message = "模型数据结构不符合预期";
            }
            return failed(mdlPath, mdlPath, null, null, mdl.length, "解析模型失败：" + message);
        }
    }

    /** 把 .vvd / .vtx 路径换算成同名 .mdl；不是模型文件时抛 IllegalArgumentException */
    public static String toMdlPath(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("VPK 内部路径不能为空");
        }
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(FileTypeConstants.mdl())) {
            return path;
        }
        for (String suffix : new String[]{FileTypeConstants.dx90Vtx(), FileTypeConstants.dx80Vtx(),
                FileTypeConstants.swVtx(), FileTypeConstants.vtx(), FileTypeConstants.vvd()}) {
            if (lower.endsWith(suffix)) {
                return path.substring(0, path.length() - suffix.length()) + FileTypeConstants.mdl();
            }
        }
        throw new IllegalArgumentException("不是可预览的模型文件：" + path);
    }

    /** @return 路径是否属于模型三件套（.mdl / .vvd / .vtx） */
    public static boolean isModelPath(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(FileTypeConstants.mdl()) || lower.endsWith(FileTypeConstants.vvd())
                || lower.endsWith(FileTypeConstants.vtx());
    }

    private static Result parse(String path, byte[] mdl, Source modelSource, Source materialSource)
            throws IOException {
        if (mdl.length < MDL_MIN_BYTES || i32(mdl, 0) != MDL_MAGIC) {
            return failed(path, path, null, null, mdl.length, "不是有效的 MDL 模型文件（缺少 IDST 标识）");
        }
        int version = i32(mdl, 4);
        long checksum = Integer.toUnsignedLong(i32(mdl, MDL_CHECKSUM));
        int flags = i32(mdl, MDL_FLAGS);

        // ---- 同名的顶点与索引文件 ----
        String base = path.substring(0, path.length() - FileTypeConstants.mdl().length());
        String vvdPath = base + FileTypeConstants.vvd();
        byte[] vvd = modelSource.exists(vvdPath) ? modelSource.read(vvdPath) : null;
        if (vvd == null || vvd.length < 64 || i32(vvd, 0) != VVD_MAGIC) {
            return failed(path, path, vvdPath, null, mdl.length, "缺少顶点数据文件 " + vvdPath + "，无法预览模型");
        }
        String vtxPath = null;
        byte[] vtx = null;
        for (String suffix : new String[]{FileTypeConstants.dx90Vtx(), FileTypeConstants.swVtx(),
                FileTypeConstants.vtx()}) {
            String candidate = base + suffix;
            if (modelSource.exists(candidate)) {
                vtxPath = candidate;
                vtx = modelSource.read(candidate);
                break;
            }
        }
        if (vtx == null) {
            return failed(path, path, vvdPath, null, mdl.length,
                    "缺少索引数据文件 " + base + FileTypeConstants.dx90Vtx() + "，无法预览模型");
        }
        if (vtx.length < 36 || i32(vtx, 0) != VTX_VERSION || i32(vtx, VTX_NUM_LODS) <= 0) {
            return failed(path, path, vvdPath, vtxPath, mdl.length,
                    "暂不支持 VTX v" + i32(vtx, 0) + "，目前仅支持含 LOD 数据的 v7 文件");
        }
        String phyPath = modelSource.exists(base + FileTypeConstants.phy())
                ? base + FileTypeConstants.phy() : null;

        List<String> warnings = new ArrayList<>();
        if (version != MDL_L4D2_VERSION) {
            warnings.add("MDL 版本为 v" + version + "（L4D2 通常为 v49），按 v49 的结构解析，结果可能不完整");
        }

        // ---- 贴图目录与贴图名 ----
        int numTextureDirs = clampCount(i32(mdl, MDL_NUM_TEXTURE_DIRS), 64, "贴图目录数量");
        int textureDirIndex = i32(mdl, MDL_TEXTURE_DIR_INDEX);
        List<String> textureDirs = new ArrayList<>(numTextureDirs);
        for (int i = 0; i < numTextureDirs; i++) {
            // 贴图目录表存的是字符串的绝对偏移（与贴图记录、Body 部件记录“相对自身”的写法不同）
            textureDirs.add(cstring(mdl, i32(mdl, textureDirIndex + i * 4)));
        }
        int numTextures = clampCount(i32(mdl, MDL_NUM_TEXTURES), MAX_TEXTURES, "贴图数量");
        int textureIndex = i32(mdl, MDL_TEXTURE_INDEX);
        List<String> textureNames = new ArrayList<>(numTextures);
        for (int i = 0; i < numTextures; i++) {
            int record = textureIndex + i * TEXTURE_BYTES;
            textureNames.add(cstring(mdl, record + i32(mdl, record)));
        }

        // ---- 皮肤引用表：网格记录的是引用表下标，经它映射到贴图下标 ----
        int numSkinRef = clampCount(i32(mdl, MDL_NUM_SKIN_REF), MAX_TEXTURES, "皮肤引用数量");
        int numSkinFamilies = clampCount(i32(mdl, MDL_NUM_SKIN_FAMILIES), 256, "皮肤数量");
        int skinIndex = i32(mdl, MDL_SKIN_INDEX);
        int[] skinRef = new int[numSkinRef];
        for (int i = 0; i < numSkinRef; i++) {
            skinRef[i] = u16(mdl, skinIndex + i * 2);
        }
        if (numSkinFamilies > 1) {
            warnings.add("模型包含 " + numSkinFamilies + " 套皮肤，预览只显示第一套");
        }

        // ---- 材质：查找并解析 .vmt，得到基础贴图路径 ----
        List<VpkModelMaterial> materials = new ArrayList<>(numTextures);
        for (int i = 0; i < numTextures; i++) {
            materials.add(VpkMaterialResolver.resolve(i, textureNames.get(i), textureDirs, materialSource));
        }

        // ---- VVD 头部 ----
        int lodVertexCount = i32(vvd, VVD_NUM_LOD_VERTICES);
        int vertexDataStart = i32(vvd, VVD_VERTEX_DATA_START);
        if (lodVertexCount <= 0 || lodVertexCount > MAX_VERTICES) {
            throw new IllegalArgumentException("顶点数量异常：" + lodVertexCount);
        }
        if (vertexDataStart < 64 || vertexDataStart + (long) lodVertexCount * VVD_VERTEX_BYTES > vvd.length) {
            throw new IllegalArgumentException("顶点数据范围超出 .vvd 文件长度");
        }

        // ---- 骨骼（绑定姿势的世界坐标）----
        int numBones = clampCount(i32(mdl, MDL_NUM_BONES), MAX_BONES, "骨骼数量");
        int boneIndex = i32(mdl, MDL_BONE_INDEX);
        List<VpkModelBone> bones = new ArrayList<>(numBones);
        double[][] boneWorld = new double[numBones][3];
        double[][] boneRotation = new double[numBones][4];
        for (int i = 0; i < numBones; i++) {
            int bone = boneIndex + i * BONE_BYTES;
            String name = cstring(mdl, bone + i32(mdl, bone + BONE_NAME_INDEX));
            int parent = i32(mdl, bone + BONE_PARENT);
            float px = f32(mdl, bone + BONE_POS);
            float py = f32(mdl, bone + BONE_POS + 4);
            float pz = f32(mdl, bone + BONE_POS + 8);
            double[] quat = {f32(mdl, bone + BONE_QUAT), f32(mdl, bone + BONE_QUAT + 4),
                    f32(mdl, bone + BONE_QUAT + 8), f32(mdl, bone + BONE_QUAT + 12)};
            if (parent >= 0 && parent < i) {
                // 子骨骼的位置在父骨骼的坐标系里：先用父骨骼的世界旋转把它转到世界坐标，再加上父骨骼的位置
                double[] rotated = rotate(boneRotation[parent], px, py, pz);
                boneWorld[i][0] = boneWorld[parent][0] + rotated[0];
                boneWorld[i][1] = boneWorld[parent][1] + rotated[1];
                boneWorld[i][2] = boneWorld[parent][2] + rotated[2];
                boneRotation[i] = multiply(boneRotation[parent], quat);
            } else {
                parent = -1;
                boneWorld[i] = new double[]{px, py, pz};
                boneRotation[i] = quat;
            }
            bones.add(new VpkModelBone(i, name, parent,
                    (float) boneWorld[i][0], (float) boneWorld[i][1], (float) boneWorld[i][2]));
        }

        // ---- 动画序列名称（只有 v49 的序列结构长度是确定的）----
        // 序列记录：第 1 个 int 是编译器写的自身偏移占位（负的记录起点），不是名称偏移；
        // 名称偏移在记录 +4 处，且相对记录起点计算。
        int sequenceCount = clampCount(i32(mdl, MDL_NUM_SEQUENCES), 100_000, "动画序列数量");
        List<String> sequences = new ArrayList<>(Math.min(sequenceCount, MAX_SEQUENCES));
        if (version == MDL_L4D2_VERSION) {
            int sequenceIndex = i32(mdl, MDL_SEQUENCE_INDEX);
            for (int i = 0; i < Math.min(sequenceCount, MAX_SEQUENCES); i++) {
                int record = sequenceIndex + i * SEQUENCE_BYTES;
                sequences.add(sequenceLabel(mdl, record));
            }
        }

        // ---- 遍历 Body 部件 / 模型变体 / 网格 ----
        int numBodyparts = clampCount(i32(mdl, MDL_NUM_BODYPARTS), MAX_BODYPARTS, "Body 部件数量");
        int bodypartIndex = i32(mdl, MDL_BODYPART_INDEX);
        int vtxBodyparts = Math.max(0, i32(vtx, VTX_NUM_BODYPARTS));
        int vtxBodypartOffset = i32(vtx, VTX_BODYPART_INDEX);
        if (vtxBodyparts != numBodyparts) {
            warnings.add(".mdl 与 .vtx 的 Body 部件数量不一致（" + numBodyparts + " / " + vtxBodyparts + "），"
                    + "两个文件可能不是同一次编译的产物");
        }

        List<VpkModelPart> parts = new ArrayList<>();
        List<Geometry> geometries = new ArrayList<>();
        int vertexCursor = 0;
        int indexCursor = 0;
        int totalVertices = 0;
        int totalTriangles = 0;
        int skippedTriangles = 0;
        int modelVertexBase = 0;
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        boolean meshCountMismatch = false;

        for (int bi = 0; bi < numBodyparts; bi++) {
            int bodypart = bodypartIndex + bi * BODYPART_BYTES;
            String bodypartName = cstring(mdl, bodypart + i32(mdl, bodypart));
            int numModels = clampCount(i32(mdl, bodypart + BODYPART_NUM_MODELS), MAX_MODELS_PER_BODYPART, "模型变体数量");
            int modelOffset = i32(mdl, bodypart + BODYPART_MODEL_INDEX);
            int vtxBodypart = vtxBodypartOffset + bi * 8;
            int vtxNumModels = bi < vtxBodyparts ? Math.max(0, i32(vtx, vtxBodypart)) : 0;
            int vtxModelOffset = bi < vtxBodyparts ? i32(vtx, vtxBodypart + 4) : 0;

            for (int mi = 0; mi < numModels; mi++) {
                int model = bodypart + modelOffset + mi * MODEL_BYTES;
                String modelName = cstringFixed(mdl, model, 64);
                int numMeshes = clampCount(i32(mdl, model + MODEL_NUM_MESHES), MAX_MESHES, "网格数量");
                int meshOffset = i32(mdl, model + MODEL_MESH_INDEX);
                int modelVertices = i32(mdl, model + MODEL_NUM_VERTICES);

                // VTX 中该模型变体的 LOD0（最高细节）；预览只画这一级
                int lodMeshes = 0;
                int lodMeshOffset = 0;
                if (mi < vtxNumModels) {
                    int vtxModel = vtxBodypart + vtxModelOffset + mi * 8;
                    int lodRecord = vtxModel + i32(vtx, vtxModel + 4);
                    lodMeshes = Math.max(0, i32(vtx, lodRecord));
                    lodMeshOffset = i32(vtx, lodRecord + 4);
                }
                int usableMeshes = Math.min(numMeshes, lodMeshes);
                if (usableMeshes != numMeshes) {
                    meshCountMismatch = true;
                }

                List<VpkModelMesh> partMeshes = new ArrayList<>(usableMeshes);
                int partVertices = 0;
                int partTriangles = 0;

                for (int k = 0; k < usableMeshes; k++) {
                    int meshRecord = model + meshOffset + k * MESH_BYTES;
                    int materialRef = i32(mdl, meshRecord + MESH_MATERIAL);
                    int meshVertices = Math.max(0, i32(mdl, meshRecord + MESH_NUM_VERTICES));
                    int meshVertexOffset = i32(mdl, meshRecord + MESH_VERTEX_OFFSET);
                    int materialIndex = materialRef >= 0 && materialRef < skinRef.length ? skinRef[materialRef] : -1;
                    String materialName = materialIndex >= 0 && materialIndex < textureNames.size()
                            ? textureNames.get(materialIndex) : "";

                    // 网格顶点在 VVD 中的范围：模型变体顶点起点 + 网格顶点偏移
                    int vertexBase = modelVertexBase + meshVertexOffset;
                    int available = Math.max(0, Math.min(meshVertices, lodVertexCount - vertexBase));
                    TriangleSink sink = new TriangleSink();

                    int meshHeader = vtxBodypart + vtxModelOffset + mi * 8;
                    meshHeader = meshHeader + i32(vtx, meshHeader + 4) + lodMeshOffset + k * VTX_MESH_BYTES;
                    int numGroups = clampCount(i32(vtx, meshHeader), MAX_STRIP_GROUPS, "strip group 数量");
                    int groupOffset = i32(vtx, meshHeader + 4);
                    for (int g = 0; g < numGroups; g++) {
                        int group = meshHeader + groupOffset + g * VTX_STRIP_GROUP_BYTES;
                        int numGroupVertices = clampCount(i32(vtx, group), MAX_VERTICES, "strip group 顶点数量");
                        int groupVertexOffset = i32(vtx, group + 4);
                        int groupIndexOffset = i32(vtx, group + 12);
                        int numStrips = clampCount(i32(vtx, group + 16), MAX_STRIPS, "strip 数量");
                        int stripOffset = i32(vtx, group + 20);
                        if (groupVertexOffset < 0
                                || (long) group + groupVertexOffset + (long) numGroupVertices * VTX_GROUP_VERTEX_BYTES > vtx.length) {
                            throw new IllegalArgumentException("VTX 顶点映射数据超出文件长度");
                        }
                        // strip 索引指向的是本组 Vertex_t 数组的下标，需要先读出 origMeshVertID 才对应 VVD 网格顶点
                        int[] groupVertexMap = new int[numGroupVertices];
                        for (int i = 0; i < numGroupVertices; i++) {
                            groupVertexMap[i] = u16(vtx, group + groupVertexOffset
                                    + i * VTX_GROUP_VERTEX_BYTES + VTX_VERTEX_ORIG_ID);
                        }
                        for (int s = 0; s < numStrips; s++) {
                            int strip = group + stripOffset + s * VTX_STRIP_BYTES;
                            int stripIndices = Math.max(0, i32(vtx, strip));
                            int indexStart = group + groupIndexOffset + i32(vtx, strip + 4);
                            int stripFlags = i32(vtx, strip + 18);
                            if (indexStart < 0 || indexStart + 2L * stripIndices > vtx.length) {
                                throw new IllegalArgumentException("VTX 索引数据超出文件长度");
                            }
                            boolean triStrip = (stripFlags & STRIP_FLAG_TRISTRIP) != 0
                                    && (stripFlags & STRIP_FLAG_TRILIST) == 0;
                            if (triStrip) {
                                // 三角带：每滑动一格产生一个三角形，奇偶交替翻转顶点顺序以保持朝向一致
                                for (int t = 0; t + 2 < stripIndices; t++) {
                                    int a = mapGroupVertex(groupVertexMap, u16(vtx, indexStart + t * 2));
                                    int b = mapGroupVertex(groupVertexMap, u16(vtx, indexStart + t * 2 + 2));
                                    int c = mapGroupVertex(groupVertexMap, u16(vtx, indexStart + t * 2 + 4));
                                    if ((t & 1) == 0) {
                                        sink.accept(a, c, b, available, vertexBase, lodVertexCount);
                                    } else {
                                        sink.accept(a, b, c, available, vertexBase, lodVertexCount);
                                    }
                                }
                            } else {
                                // 三角列表（未标记类型的 strip 也按列表处理）
                                for (int t = 0; t + 2 < stripIndices; t += 3) {
                                    int a = mapGroupVertex(groupVertexMap, u16(vtx, indexStart + t * 2));
                                    int b = mapGroupVertex(groupVertexMap, u16(vtx, indexStart + t * 2 + 2));
                                    int c = mapGroupVertex(groupVertexMap, u16(vtx, indexStart + t * 2 + 4));
                                    sink.accept(a, b, c, available, vertexBase, lodVertexCount);
                                }
                            }
                        }
                    }

                    int[] triangles = sink.triangles();
                    int triangleCount = triangles.length / 3;
                    if (triangleCount == 0 && meshVertices > 0) {
                        // 没有可画三角形的网格不占用二进制数据空间
                        skippedTriangles += sink.skipped;
                        continue;
                    }
                    VpkModelMesh mesh = new VpkModelMesh(bi, mi, k, materialIndex, materialName,
                            vertexCursor, available, indexCursor, triangles.length, triangleCount);
                    geometries.add(new Geometry(mesh, triangles, vertexBase));
                    partMeshes.add(mesh);
                    vertexCursor += available;
                    indexCursor += triangles.length;
                    partVertices += available;
                    partTriangles += triangleCount;
                    skippedTriangles += sink.skipped;

                    // 包围盒按实际被三角形引用的顶点计算
                    for (int localIndex : triangles) {
                        int offset = vertexDataStart + (vertexBase + localIndex) * VVD_VERTEX_BYTES + VVD_VERTEX_POS;
                        double x = f32(vvd, offset);
                        double y = f32(vvd, offset + 4);
                        double z = f32(vvd, offset + 8);
                        if (x < minX) minX = x;
                        if (y < minY) minY = y;
                        if (z < minZ) minZ = z;
                        if (x > maxX) maxX = x;
                        if (y > maxY) maxY = y;
                        if (z > maxZ) maxZ = z;
                    }
                }
                totalVertices += partVertices;
                totalTriangles += partTriangles;
                if (totalTriangles > MAX_TRIANGLES) {
                    throw new IllegalArgumentException("三角形数量超过预览上限：" + MAX_TRIANGLES);
                }
                parts.add(new VpkModelPart(bi, bodypartName, mi, modelName, partVertices, partTriangles, partMeshes));
                modelVertexBase += Math.max(0, modelVertices);
            }
        }

        if (skippedTriangles > 0) {
            warnings.add("有 " + skippedTriangles + " 个三角形的顶点索引越界，已跳过（文件数据可能已损坏）");
        }
        if (meshCountMismatch) {
            warnings.add(".mdl 与 .vtx 的网格数量不一致，只显示两个文件都包含的网格");
        }
        if (totalTriangles == 0) {
            return failed(path, path, vvdPath, vtxPath, mdl.length, "模型没有可显示的三角形");
        }

        VpkModelPreview preview = new VpkModelPreview(
                true,
                null,
                path,
                path,
                vvdPath,
                vtxPath,
                phyPath,
                mdl.length,
                version,
                checksum,
                cstringFixed(mdl, MDL_NAME, 64),
                flags,
                List.copyOf(warnings),
                totalVertices,
                totalTriangles,
                skippedTriangles,
                numBones,
                List.copyOf(bones),
                List.copyOf(parts),
                List.copyOf(materials),
                sequenceCount,
                List.copyOf(sequences),
                minX, minY, minZ, maxX, maxY, maxZ
        );
        return new Result(preview, vvd, vertexDataStart, geometries);
    }

    private static Result failed(String path, String mdlPath, String vvdPath, String vtxPath,
                                 long mdlSize, String reason) {
        VpkModelPreview preview = new VpkModelPreview(
                false, reason, path, mdlPath, vvdPath, vtxPath, null, mdlSize,
                0, 0, "", 0, List.of(), 0, 0, 0, 0, List.of(), List.of(), List.of(), 0, List.of(),
                0, 0, 0, 0, 0, 0
        );
        return new Result(preview, new byte[0], 0, List.of());
    }

    // ==================== 数学：四元数旋转 ====================

    /** 用单位四元数 q=(x,y,z,w) 旋转向量 (x,y,z) */
    private static double[] rotate(double[] q, double x, double y, double z) {
        double tx = 2 * (q[1] * z - q[2] * y);
        double ty = 2 * (q[2] * x - q[0] * z);
        double tz = 2 * (q[0] * y - q[1] * x);
        return new double[]{
                x + q[3] * tx + (q[1] * tz - q[2] * ty),
                y + q[3] * ty + (q[2] * tx - q[0] * tz),
                z + q[3] * tz + (q[0] * ty - q[1] * tx)
        };
    }

    /** 四元数相乘（先应用 b 再应用 a） */
    private static double[] multiply(double[] a, double[] b) {
        return new double[]{
                a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
                a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
                a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
                a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
        };
    }

    /** 把 strip group 内局部顶点索引映射成网格顶点序号；越界返回 -1，交由 TriangleSink 过滤 */
    private static int mapGroupVertex(int[] groupVertexMap, int localIndex) {
        if (localIndex < 0 || localIndex >= groupVertexMap.length) {
            return -1;
        }
        return groupVertexMap[localIndex];
    }

    // ==================== 字节读取 ====================

    private static int clampCount(int value, int max, String label) {
        if (value < 0 || value > max) {
            throw new IllegalArgumentException(label + "异常：" + value);
        }
        return value;
    }

    private static int i32(byte[] data, int offset) {
        require(data, offset, 4);
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }

    private static int u16(byte[] data, int offset) {
        require(data, offset, 2);
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static float f32(byte[] data, int offset) {
        return Float.intBitsToFloat(i32(data, offset));
    }

    private static void require(byte[] data, int offset, int length) {
        if (offset < 0 || length < 0 || offset + length > data.length) {
            throw new IllegalArgumentException("数据在偏移 " + offset + " 处越界（需要 " + length + " 字节）");
        }
    }

    /** 读取以 0 结尾的字符串，最多 MAX_NAME_BYTES 字节 */
    private static String cstring(byte[] data, int offset) {
        if (offset < 0 || offset >= data.length) {
            throw new IllegalArgumentException("字符串偏移越界：" + offset);
        }
        int end = offset;
        int limit = Math.min(data.length, offset + MAX_NAME_BYTES);
        while (end < limit && data[end] != 0) {
            end++;
        }
        if (end >= limit) {
            throw new IllegalArgumentException("字符串在偏移 " + offset + " 处缺少终止符");
        }
        return new String(data, offset, end - offset, StandardCharsets.UTF_8);
    }

    /** 读取固定长度的以 0 结尾字符串（如 name[64]） */
    private static String cstringFixed(byte[] data, int offset, int maxBytes) {
        require(data, offset, maxBytes);
        int end = offset;
        while (end < offset + maxBytes && data[end] != 0) {
            end++;
        }
        return new String(data, offset, end - offset, StandardCharsets.UTF_8);
    }

    /**
     * 读取动画序列名称：偏移在记录 +4 处且相对记录起点计算，结果必须是可打印字符。
     * 个别模型该字段异常时返回空串，不让单个名称的问题中断整个预览。
     */
    private static String sequenceLabel(byte[] data, int record) {
        if (record < 0 || record + 8 > data.length) {
            return "";
        }
        int offset = record + i32(data, record + 4);
        if (offset < 0 || offset >= data.length) {
            return "";
        }
        int end = offset;
        while (end < data.length && data[end] != 0) {
            if (data[end] < 0x20 || data[end] > 0x7E) {
                return "";
            }
            end++;
        }
        if (end - offset == 0 || end - offset > 128) {
            return "";
        }
        return new String(data, offset, end - offset, StandardCharsets.US_ASCII);
    }
}
