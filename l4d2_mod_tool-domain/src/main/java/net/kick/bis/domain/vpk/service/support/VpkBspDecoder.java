package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：解析 .bsp 地图文件（Valve Source BSP v20/v21）为只读结构预览。
 * 所属领域：vpk。
 * 关键依赖：仅 JDK 标准库，数据通过 RangeReader 按需读取，避免把几十 MB 的地图整块载入内存。
 * 边界：只读解析，不写盘、不修改 VPK；解析失败返回 decodable=false 与原因。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkBspBounds;
import net.kick.bis.domain.vpk.model.valobj.VpkBspClassCount;
import net.kick.bis.domain.vpk.model.valobj.VpkBspEntity;
import net.kick.bis.domain.vpk.model.valobj.VpkBspLump;
import net.kick.bis.domain.vpk.model.valobj.VpkBspPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkBspProperty;
import net.kick.bis.domain.vpk.model.valobj.VpkBspTexture;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Source BSP 地图只读解析器。
 *
 * <p>L4D2 使用 BSP v21：文件头包含 VBSP 标识、版本号、64 个 lump 表项（偏移/长度/版本/fourCC）以及
 * 4 字节附加字段。解析器只读取文件头、实体 lump、材质表与模型包围盒，几何/光照/PAKFILE 等大块只按长度统计。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkBspDecoder {

    private static final int HEADER_SIZE = 1036;
    private static final int LUMP_COUNT = 64;
    private static final int MAX_ENTITY_COUNT = 20_000;
    private static final int MAX_ENTITY_LUMP_BYTES = 8 * 1024 * 1024;
    private static final int MAX_ENTITY_DETAILS = 160;
    private static final int MAX_ENTITY_CLASSES = 200;
    private static final int MAX_PROPERTIES_PER_ENTITY = 32;
    private static final int MAX_WORLD_PROPERTIES = 80;
    private static final int MAX_PROPERTY_VALUE_CHARS = 400;
    private static final int MAX_TEXTURE_STRING_DATA = 8 * 1024 * 1024;
    private static final int MAX_TEXTURE_TABLE_ENTRIES = 4096;
    private static final int MAX_TEXDATA_ENTRIES = 4096;
    private static final int MAX_TEXTURES = 500;

    /** 地形/装饰笔刷实体数量大且信息量低，明细列表里跳过，类型统计仍保留 */
    private static final Set<String> SKIPPED_DETAIL_CLASSES = Set.of(
            "func_detail", "func_detail_blocker", "func_brush", "func_illusionary",
            "func_viscluster", "func_occluder", "func_clip_vphysics");

    private static final String[] LUMP_NAMES = {
            "ENTITIES", "PLANES", "TEXDATA", "VERTEXES", "VISIBILITY", "NODES", "TEXINFO", "FACES",
            "LIGHTING", "OCCLUSION", "LEAFS", "FACEIDS", "EDGES", "SURFEDGES", "MODELS", "WORLDLIGHTS",
            "LEAFFACES", "LEAFBRUSHES", "BRUSHES", "BRUSHSIDES", "AREAS", "AREAPORTALS", "PORTALS", "CLUSTERS",
            "PORTALVERTS", "CLUSTERPORTALS", "DISPINFO", "ORIGINALFACES", "PHYSDISP", "PHYSCOLLIDE",
            "VERTNORMALS", "VERTNORMALINDICES", "DISP_LIGHTMAP_ALPHAS", "DISP_VERTS",
            "DISP_LIGHTMAP_SAMPLE_POSITIONS", "GAME_LUMP", "LEAFWATERDATA", "PRIMITIVES", "PRIMVERTS",
            "PRIMINDICES", "PAKFILE", "CLIPPORTALVERTS", "CUBEMAPS", "TEXDATA_STRING_DATA",
            "TEXDATA_STRING_TABLE", "OVERLAYS", "LEAFMINDISTTOWATER", "FACE_MACRO_TEXTURE_INFO",
            "DISP_TRIS", "PHYSCOLLIDESURFACE", "WATEROVERLAYS", "LEAF_AMBIENT_INDEX_HDR",
            "LEAF_AMBIENT_INDEX", "LIGHTING_HDR", "WORLDLIGHTS_HDR", "LEAF_AMBIENT_LIGHTING_HDR",
            "LEAF_AMBIENT_LIGHTING", "XZIPPAKFILE", "FACES_HDR", "MAP_FLAGS", "OVERLAY_FADES",
            "OVERLAY_SYSTEM_LEVELS", "PHYSLEVEL", "DISP_MULTIBLEND"
    };

    private VpkBspDecoder() {
    }

    /** 按需读取指定偏移的一段字节；由 VPK 归档或编辑工作区提供实现 */
    @FunctionalInterface
    public interface RangeReader {
        byte[] read(long offset, int length) throws IOException;
    }

    private record Lump(int offset, int length, int version) {
    }

    private record Token(String value, int next) {
    }

    /**
     * 解析 BSP 文件为只读结构预览。
     *
     * @param path     VPK 内部路径
     * @param fileSize 文件完整字节数
     * @param reader   范围读取器
     * @return 结构化预览；版本不支持或数据损坏时 decodable=false 并给出原因
     * @throws IOException           读取底层文件失败
     * @throws IllegalArgumentException 文件过小或不是 VBSP 文件
     */
    public static VpkBspPreview decode(String path, long fileSize, RangeReader reader) throws IOException {
        if (fileSize < HEADER_SIZE) {
            throw new IllegalArgumentException(".bsp 文件过小，缺少 BSP 文件头");
        }
        byte[] header = reader.read(0, HEADER_SIZE);
        if (header == null || header.length < HEADER_SIZE
                || header[0] != 'V' || header[1] != 'B' || header[2] != 'S' || header[3] != 'P') {
            throw new IllegalArgumentException("不是有效的 BSP 文件（缺少 VBSP 标识）");
        }
        int version = readInt(header, 4);
        if (version != 20 && version != 21) {
            return invalid(path, fileSize, version,
                    "暂不支持 BSP v" + version + "（当前支持 Source BSP v20 / v21）");
        }
        int lumpsBase = detectLumpsBase(header, fileSize);
        if (lumpsBase < 0) {
            return invalid(path, fileSize, version, "BSP lump 表超出文件范围，文件可能已损坏");
        }
        try {
            return parse(path, fileSize, version, header, lumpsBase, reader);
        } catch (RuntimeException e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return invalid(path, fileSize, version, "BSP 解析失败：" + message);
        }
    }

    private static VpkBspPreview parse(String path, long fileSize, int version, byte[] header,
                                       int lumpsBase, RangeReader reader) throws IOException {
        Lump[] lumps = new Lump[LUMP_COUNT];
        List<VpkBspLump> lumpItems = new ArrayList<>();
        for (int i = 0; i < LUMP_COUNT; i++) {
            int base = lumpsBase + i * 16;
            Lump lump = new Lump(readInt(header, base), readInt(header, base + 4), readInt(header, base + 8));
            lumps[i] = lump;
            if (lump.length() > 0) {
                String name = i < LUMP_NAMES.length ? LUMP_NAMES[i] : "LUMP_" + i;
                lumpItems.add(new VpkBspLump(i, name, lump.offset(), lump.length(), lump.version()));
            }
        }

        int planeCount = countBySize(lumps[1], 20);
        int vertexCount = countBySize(lumps[3], 12);
        int faceCount = countBySize(lumps[7], 56);
        if (faceCount == 0) {
            faceCount = countBySize(lumps[58], 56);
        }
        int modelCount = countBySize(lumps[14], 48);
        int brushCount = countBySize(lumps[18], 12);
        int leafCount = countBySize(lumps[10], 32);
        int nodeCount = countBySize(lumps[5], 32);
        int areaCount = countBySize(lumps[20], 8);
        int cubemapCount = countBySize(lumps[42], 16);
        int overlayCount = countBySize(lumps[45], 352);

        VpkBspBounds bounds = readBounds(reader, lumps[14]);
        EntitySummary entitySummary = readEntities(reader, lumps[0]);
        TextureSummary textureSummary = readTextures(reader, lumps[2], lumps[43], lumps[44]);

        return new VpkBspPreview(
                path, fileSize, version, true, null,
                entitySummary.entityCount(), entitySummary.classCount(),
                textureSummary.totalCount(), textureSummary.truncated(), entitySummary.detailsTruncated(),
                planeCount, vertexCount, faceCount, modelCount, brushCount,
                leafCount, nodeCount, areaCount, cubemapCount, overlayCount,
                bounds, entitySummary.mapProperties(), entitySummary.classCounts(),
                entitySummary.entities(), textureSummary.textures(), List.copyOf(lumpItems));
    }

    private static VpkBspPreview invalid(String path, long fileSize, int version, String reason) {
        return new VpkBspPreview(
                path, fileSize, version, false, reason,
                0, 0, 0, false, false,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                null, List.of(), List.of(), List.of(), List.of(), List.of());
    }

    /** L4D2 v21 的 lump 表位于 12 字节头之后；同时兼容传统 8 字节头布局 */
    private static int detectLumpsBase(byte[] header, long fileSize) {
        for (int base : new int[]{12, 8}) {
            if (base + LUMP_COUNT * 16 > header.length) {
                continue;
            }
            if (lumpsValid(header, base, fileSize)) {
                return base;
            }
        }
        return -1;
    }

    private static boolean lumpsValid(byte[] header, int base, long fileSize) {
        for (int i = 0; i < LUMP_COUNT; i++) {
            int pos = base + i * 16;
            int offset = readInt(header, pos);
            int length = readInt(header, pos + 4);
            if (offset < 0 || length < 0) {
                return false;
            }
            if (length > 0 && (offset < 12 || (long) offset + length > fileSize)) {
                return false;
            }
        }
        return true;
    }

    private static int countBySize(Lump lump, int recordSize) {
        if (lump == null || lump.length() <= 0) {
            return 0;
        }
        return lump.length() / recordSize;
    }

    private static VpkBspBounds readBounds(RangeReader reader, Lump models) throws IOException {
        if (models.length() < 48) {
            return null;
        }
        byte[] bytes = reader.read(models.offset(), 48);
        if (bytes == null || bytes.length < 48) {
            return null;
        }
        double[] values = new double[6];
        for (int i = 0; i < 6; i++) {
            float value = Float.intBitsToFloat(readInt(bytes, i * 4));
            if (!Float.isFinite(value) || Math.abs(value) > 10_000_000f) {
                return null;
            }
            values[i] = value;
        }
        if (values[3] < values[0] || values[4] < values[1] || values[5] < values[2]) {
            return null;
        }
        return new VpkBspBounds(values[0], values[1], values[2],
                values[3], values[4], values[5]);
    }

    private record EntitySummary(
            int entityCount,
            int classCount,
            boolean detailsTruncated,
            List<VpkBspProperty> mapProperties,
            List<VpkBspClassCount> classCounts,
            List<VpkBspEntity> entities) {
    }

    private static EntitySummary readEntities(RangeReader reader, Lump entityLump) throws IOException {
        if (entityLump.length() <= 0) {
            return new EntitySummary(0, 0, false, List.of(), List.of(), List.of());
        }
        int readLength = Math.min(entityLump.length(), MAX_ENTITY_LUMP_BYTES);
        byte[] bytes = reader.read(entityLump.offset(), readLength);
        if (bytes == null || bytes.length == 0) {
            return new EntitySummary(0, 0, false, List.of(), List.of(), List.of());
        }
        String text = new String(bytes, StandardCharsets.UTF_8);
        List<Map<String, String>> blocks = parseEntityBlocks(text, MAX_ENTITY_COUNT);

        List<VpkBspProperty> mapProperties = List.of();
        Map<String, Integer> counts = new HashMap<>();
        List<VpkBspEntity> details = new ArrayList<>();
        boolean detailsTruncated = false;
        int entityCount = 0;

        for (int index = 0; index < blocks.size(); index++) {
            Map<String, String> props = blocks.get(index);
            String className = props.get("classname");
            boolean worldspawn = "worldspawn".equals(className)
                    || (index == 0 && (className == null || className.isBlank()));
            if (worldspawn) {
                if (mapProperties.isEmpty()) {
                    mapProperties = toProperties(props, MAX_WORLD_PROPERTIES, MAX_PROPERTY_VALUE_CHARS, true);
                }
                continue;
            }
            if (className == null || className.isBlank()) {
                className = "unknown";
            }
            entityCount++;
            counts.merge(className, 1, Integer::sum);
            if (!SKIPPED_DETAIL_CLASSES.contains(className)) {
                if (details.size() < MAX_ENTITY_DETAILS) {
                    details.add(new VpkBspEntity(
                            className,
                            props.getOrDefault("targetname", ""),
                            props.getOrDefault("origin", ""),
                            toProperties(props, MAX_PROPERTIES_PER_ENTITY, MAX_PROPERTY_VALUE_CHARS, false)));
                } else {
                    detailsTruncated = true;
                }
            }
        }

        List<VpkBspClassCount> classCounts = new ArrayList<>(counts.entrySet().stream()
                .map(entry -> new VpkBspClassCount(entry.getKey(), entry.getValue()))
                .toList());
        classCounts.sort(Comparator.comparingInt(VpkBspClassCount::getCount).reversed()
                .thenComparing(VpkBspClassCount::getClassName, String.CASE_INSENSITIVE_ORDER));
        int classCount = classCounts.size();
        if (classCounts.size() > MAX_ENTITY_CLASSES) {
            classCounts = new ArrayList<>(classCounts.subList(0, MAX_ENTITY_CLASSES));
        }
        return new EntitySummary(entityCount, classCount, detailsTruncated,
                mapProperties, List.copyOf(classCounts), List.copyOf(details));
    }

    private static List<Map<String, String>> parseEntityBlocks(String text, int maxEntities) {
        List<Map<String, String>> blocks = new ArrayList<>();
        int i = 0;
        int n = text.length();
        while (i < n && blocks.size() < maxEntities) {
            while (i < n && text.charAt(i) != '{') {
                i++;
            }
            if (i >= n) {
                break;
            }
            i++;
            LinkedHashMap<String, String> props = new LinkedHashMap<>();
            while (i < n) {
                while (i < n && Character.isWhitespace(text.charAt(i))) {
                    i++;
                }
                if (i >= n) {
                    break;
                }
                char c = text.charAt(i);
                if (c == '}') {
                    i++;
                    break;
                }
                if (c != '"') {
                    i++;
                    continue;
                }
                Token key = readQuoted(text, i);
                i = key.next();
                while (i < n && Character.isWhitespace(text.charAt(i))) {
                    i++;
                }
                String value = "";
                if (i < n && text.charAt(i) == '"') {
                    Token val = readQuoted(text, i);
                    value = val.value();
                    i = val.next();
                }
                if (!key.value().isEmpty()) {
                    props.put(key.value(), value);
                }
            }
            if (!props.isEmpty()) {
                blocks.add(props);
            }
        }
        return blocks;
    }

    /** 读取带转义的双引号字符串；start 指向开头的双引号 */
    private static Token readQuoted(String text, int start) {
        StringBuilder sb = new StringBuilder();
        int i = start + 1;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i++);
            if (c == '"') {
                break;
            }
            if (c == '\\' && i < n) {
                char escaped = text.charAt(i++);
                switch (escaped) {
                    case 'n' -> appendCapped(sb, '\n');
                    case 't' -> appendCapped(sb, '\t');
                    case 'r' -> appendCapped(sb, '\r');
                    default -> appendCapped(sb, escaped);
                }
                continue;
            }
            appendCapped(sb, c);
        }
        return new Token(sb.toString(), i);
    }

    private static void appendCapped(StringBuilder sb, char c) {
        if (sb.length() < MAX_PROPERTY_VALUE_CHARS) {
            sb.append(c);
        }
    }

    private static List<VpkBspProperty> toProperties(Map<String, String> props, int maxCount,
                                                     int maxValueChars, boolean skipClassname) {
        List<VpkBspProperty> list = new ArrayList<>();
        for (Map.Entry<String, String> entry : props.entrySet()) {
            if (list.size() >= maxCount) {
                break;
            }
            if (skipClassname && "classname".equals(entry.getKey())) {
                continue;
            }
            String value = entry.getValue() == null ? "" : entry.getValue();
            if (value.length() > maxValueChars) {
                value = value.substring(0, maxValueChars) + "…";
            }
            list.add(new VpkBspProperty(entry.getKey(), value));
        }
        return List.copyOf(list);
    }

    private record TextureSummary(
            int totalCount,
            boolean truncated,
            List<VpkBspTexture> textures) {
    }

    private static TextureSummary readTextures(RangeReader reader, Lump texDataLump,
                                               Lump stringDataLump, Lump stringTableLump) throws IOException {
        if (texDataLump.length() < 32 || stringDataLump.length() <= 0 || stringTableLump.length() < 4) {
            return new TextureSummary(0, false, List.of());
        }
        int tableBytes = Math.min(stringTableLump.length(), MAX_TEXTURE_TABLE_ENTRIES * 4);
        tableBytes -= tableBytes % 4;
        byte[] table = reader.read(stringTableLump.offset(), tableBytes);
        int dataBytes = Math.min(stringDataLump.length(), MAX_TEXTURE_STRING_DATA);
        byte[] stringData = reader.read(stringDataLump.offset(), dataBytes);
        int texBytes = Math.min(texDataLump.length(), MAX_TEXDATA_ENTRIES * 32);
        texBytes -= texBytes % 32;
        byte[] texData = reader.read(texDataLump.offset(), texBytes);
        if (table == null || stringData == null || texData == null
                || table.length < 4 || stringData.length == 0 || texData.length < 32) {
            return new TextureSummary(0, false, List.of());
        }

        int tableCount = table.length / 4;
        String[] names = new String[tableCount];
        for (int i = 0; i < tableCount; i++) {
            int stringOffset = readInt(table, i * 4);
            names[i] = readCString(stringData, stringOffset);
        }

        Map<String, VpkBspTexture> unique = new HashMap<>();
        int entries = texData.length / 32;
        for (int i = 0; i < entries; i++) {
            int base = i * 32;
            int nameId = readInt(texData, base + 12);
            int width = readInt(texData, base + 16);
            int height = readInt(texData, base + 20);
            if (nameId < 0 || nameId >= tableCount) {
                continue;
            }
            String name = names[nameId];
            if (name == null || name.isBlank()) {
                continue;
            }
            if (width < 0 || width > 65536) {
                width = 0;
            }
            if (height < 0 || height > 65536) {
                height = 0;
            }
            unique.putIfAbsent(name.toLowerCase(Locale.ROOT), new VpkBspTexture(name, width, height));
        }

        List<VpkBspTexture> all = new ArrayList<>(unique.values());
        all.sort(Comparator.comparing(VpkBspTexture::getName, String.CASE_INSENSITIVE_ORDER));
        boolean truncated = all.size() > MAX_TEXTURES;
        if (truncated) {
            all = new ArrayList<>(all.subList(0, MAX_TEXTURES));
        }
        return new TextureSummary(unique.size(), truncated, List.copyOf(all));
    }

    private static String readCString(byte[] data, int offset) {
        if (offset < 0 || offset >= data.length) {
            return null;
        }
        int end = offset;
        while (end < data.length && data[end] != 0) {
            end++;
        }
        String name = new String(data, offset, end - offset, StandardCharsets.ISO_8859_1).trim();
        return name.isEmpty() ? null : name;
    }

    private static int readInt(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }
}