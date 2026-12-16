package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：解析 .pcf 粒子文件（Valve 二进制 DMX 4 / pcf 2）为只读结构预览。
 * 所属领域：vpk。
 * 关键依赖：仅 JDK 标准库，保证 GraalVM native 可用。
 * 边界：只读解析，不写盘、不修改 VPK；解析失败返回 decodable=false 与原因。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkPcfComponent;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfProperty;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfSystem;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Valve 二进制 DMX（binary 4 / format pcf 2）解析器。
 *
 * <p>文件结构：文本文件头 → 字符串表（uint32 数量 + NUL 结尾字符串数组）→ 元素头列表
 * （u16 类型下标、u16 名称下标、16 字节 GUID）→ 按元素顺序排列的属性列表
 * （uint32 属性数量，随后每条属性为 u16 名称下标 + u8 类型 + 类型化数据）。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkPcfDecoder {

    private static final int MAX_ELEMENTS = 100_000;
    private static final int MAX_STRINGS = 500_000;
    private static final int MAX_ARRAY_ITEMS = 2_000_000;
    private static final int MAX_DISPLAY_ITEMS = 8;

    private static final Pattern HEADER_PATTERN = Pattern.compile(
            "encoding\\s+binary\\s+(\\d+)\\s+format\\s+([A-Za-z0-9_]+)\\s+(\\d+)");

    private VpkPcfDecoder() {
    }

    /**
     * 解析 .pcf 字节为粒子系统结构预览。
     *
     * @param path VPK 内部路径
     * @param data 文件完整字节
     * @return 结构化预览；版本不支持或数据损坏时 decodable=false 并给出原因
     * 异常：data 为空或不是 DMX 文件时抛 IllegalArgumentException
     */
    public static VpkPcfPreview decode(String path, byte[] data) {
        if (data == null || data.length < 16) {
            throw new IllegalArgumentException(".pcf 文件过小，缺少 DMX 文件头");
        }
        int nul = -1;
        for (int i = 0; i < Math.min(data.length, 256); i++) {
            if (data[i] == 0) {
                nul = i;
                break;
            }
        }
        if (nul < 0) {
            throw new IllegalArgumentException("不是有效的 DMX 文件（缺少文件头结束符）");
        }
        String header = new String(data, 0, nul, StandardCharsets.US_ASCII).trim();
        if (!header.contains("<!--") && !header.contains("dmx")) {
            throw new IllegalArgumentException("不是有效的 DMX/PCF 文件");
        }
        Matcher matcher = HEADER_PATTERN.matcher(header);
        if (!matcher.find()) {
            return invalid(path, -1, header, "无法识别 DMX 文件头：" + header);
        }
        int encodingVersion = parseHeaderInt(matcher.group(1));
        String formatLabel = matcher.group(2) + " " + matcher.group(3);
        if (encodingVersion != 4) {
            return invalid(path, encodingVersion, formatLabel,
                    "暂不支持二进制 DMX " + encodingVersion + "（当前仅支持 L4D2 的 binary 4 / pcf 2）");
        }
        try {
            Reader reader = new Reader(data, nul + 1);
            return parseBody(path, encodingVersion, formatLabel, reader);
        } catch (RuntimeException e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return invalid(path, encodingVersion, formatLabel, "PCF 解析失败：" + message);
        }
    }

    private static int parseHeaderInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static VpkPcfPreview invalid(String path, int encodingVersion, String formatLabel,
                                         String reason) {
        return new VpkPcfPreview(path, encodingVersion, formatLabel, 0, 0,
                false, reason, List.of());
    }

    private static VpkPcfPreview parseBody(String path, int encodingVersion, String formatLabel,
                                           Reader reader) {
        int stringCount = reader.readInt();
        if (stringCount < 0 || stringCount > MAX_STRINGS) {
            throw new IllegalArgumentException("字符串表长度异常：" + stringCount);
        }
        String[] strings = new String[stringCount];
        for (int i = 0; i < stringCount; i++) {
            strings[i] = reader.readCString();
        }

        int elementCount = reader.readInt();
        if (elementCount < 0 || elementCount > MAX_ELEMENTS) {
            throw new IllegalArgumentException("元素数量异常：" + elementCount);
        }
        List<ElementMeta> elements = new ArrayList<>(elementCount);
        for (int i = 0; i < elementCount; i++) {
            int typeIndex = reader.readU16();
            int nameIndex = reader.readU16();
            reader.skip(16); // GUID
            ElementMeta meta = new ElementMeta();
            meta.type = stringAt(strings, typeIndex);
            meta.name = stringAt(strings, nameIndex);
            elements.add(meta);
        }

        // 按元素顺序读取属性列表
        for (ElementMeta element : elements) {
            int attrCount = reader.readInt();
            if (attrCount < 0 || attrCount > 100_000) {
                throw new IllegalArgumentException("属性数量异常：" + attrCount);
            }
            for (int i = 0; i < attrCount; i++) {
                int nameIndex = reader.readU16();
                int type = reader.readU8();
                String name = stringAt(strings, nameIndex);
                element.attrs.add(readAttribute(reader, strings, elements, name, type));
            }
        }

        List<VpkPcfSystem> systems = new ArrayList<>();
        for (ElementMeta element : elements) {
            if (!"DmeParticleSystemDefinition".equals(element.type)) {
                continue;
            }
            systems.add(toSystem(element, elements));
        }
        return new VpkPcfPreview(path, encodingVersion, formatLabel,
                elementCount, systems.size(), true, null, List.copyOf(systems));
    }

    private static String stringAt(String[] strings, int index) {
        if (index < 0 || index >= strings.length) {
            throw new IllegalArgumentException("字符串表下标越界：" + index);
        }
        return strings[index];
    }

    private static Attr readAttribute(Reader reader, String[] strings, List<ElementMeta> elements,
                                      String name, int type) {
        Attr attr = new Attr();
        attr.name = name;
        attr.type = type;
        switch (type) {
            case 0x01 -> { // element 引用
                int ref = reader.readInt();
                attr.refs = new int[]{ref};
                attr.display = describeRef(elements, ref);
            }
            case 0x02 -> attr.display = String.valueOf(reader.readInt());
            case 0x03 -> attr.display = fmtFloat(reader.readFloat());
            case 0x04 -> attr.display = reader.readU8() != 0 ? "true" : "false";
            case 0x05 -> attr.display = stringAt(strings, reader.readU16());
            case 0x06 -> {
                int length = reader.readInt();
                if (length < 0 || length > reader.remaining()) {
                    throw new IllegalArgumentException("二进制字段长度异常：" + length);
                }
                reader.skip(length);
                attr.display = "二进制 " + length + " 字节";
            }
            case 0x07 -> attr.display = fmtFloat(reader.readInt() / 10000f) + " s";
            case 0x08 -> {
                int r = reader.readU8();
                int g = reader.readU8();
                int b = reader.readU8();
                int a = reader.readU8();
                attr.display = String.format("#%02X%02X%02X (α=%d)", r, g, b, a);
            }
            case 0x09 -> attr.display = fmtFloats(reader, 2);
            case 0x0A -> attr.display = fmtFloats(reader, 3);
            case 0x0B -> attr.display = fmtFloats(reader, 4);
            case 0x0C -> attr.display = fmtFloats(reader, 3);
            case 0x0D -> attr.display = fmtFloats(reader, 4);
            case 0x0E -> attr.display = fmtFloats(reader, 16);
            default -> {
                if (type >= 0x0F && type <= 0x1C) {
                    int baseType = type - 0x0E; // 0x0F → element(1)，0x10 → int(2) …
                    readArray(reader, strings, elements, attr, baseType);
                } else {
                    throw new IllegalArgumentException("未知属性类型：0x" + Integer.toHexString(type));
                }
            }
        }
        return attr;
    }

    private static void readArray(Reader reader, String[] strings, List<ElementMeta> elements,
                                  Attr attr, int baseType) {
        int count = reader.readInt();
        if (count < 0 || count > MAX_ARRAY_ITEMS) {
            throw new IllegalArgumentException("数组长度异常：" + count);
        }
        if (baseType == 1) {
            int[] refs = new int[count];
            for (int i = 0; i < count; i++) {
                refs[i] = reader.readInt();
            }
            attr.refs = refs;
            attr.display = describeRefArray(elements, refs);
            return;
        }
        List<String> values = new ArrayList<>(Math.min(count, MAX_DISPLAY_ITEMS + 1));
        for (int i = 0; i < count; i++) {
            String value = readArrayItem(reader, strings, baseType, i < MAX_DISPLAY_ITEMS);
            if (i < MAX_DISPLAY_ITEMS) {
                values.add(value);
            }
        }
        attr.display = formatArrayDisplay(values, count);
    }

    private static String readArrayItem(Reader reader, String[] strings, int baseType,
                                        boolean keepValue) {
        return switch (baseType) {
            case 2 -> String.valueOf(reader.readInt());
            case 3 -> fmtFloat(reader.readFloat());
            case 4 -> reader.readU8() != 0 ? "true" : "false";
            case 5 -> reader.readCString();
            case 6 -> {
                int length = reader.readInt();
                if (length < 0 || length > reader.remaining()) {
                    throw new IllegalArgumentException("二进制数组项长度异常：" + length);
                }
                reader.skip(length);
                yield "二进制 " + length + " 字节";
            }
            case 7 -> fmtFloat(reader.readInt() / 10000f) + "s";
            case 8 -> String.format("#%02X%02X%02X%02X",
                    reader.readU8(), reader.readU8(), reader.readU8(), reader.readU8());
            case 9 -> fmtFloats(reader, 2);
            case 10, 12 -> fmtFloats(reader, 3);
            case 11, 13 -> fmtFloats(reader, 4);
            case 14 -> fmtFloats(reader, 16);
            default -> throw new IllegalArgumentException("未知数组元素类型：" + baseType);
        };
    }

    private static String formatArrayDisplay(List<String> values, int count) {
        if (count == 0) {
            return "[]";
        }
        StringBuilder builder = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(values.get(i));
        }
        if (count > values.size()) {
            builder.append(", … 共 ").append(count).append(" 项");
        }
        builder.append("]");
        return builder.toString();
    }

    private static String describeRef(List<ElementMeta> elements, int index) {
        if (index < 0 || index >= elements.size()) {
            return "(空引用)";
        }
        ElementMeta target = elements.get(index);
        return "→ " + target.name + " (" + target.type + ")";
    }

    private static String describeRefArray(List<ElementMeta> elements, int[] refs) {
        if (refs.length == 0) {
            return "[]";
        }
        StringBuilder builder = new StringBuilder();
        int limit = Math.min(refs.length, MAX_DISPLAY_ITEMS);
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                builder.append(", ");
            }
            int ref = refs[i];
            builder.append(ref >= 0 && ref < elements.size() ? elements.get(ref).name : "空");
        }
        if (refs.length > limit) {
            builder.append(" … 共 ").append(refs.length).append(" 项");
        }
        return builder.toString();
    }

    private static VpkPcfSystem toSystem(ElementMeta element, List<ElementMeta> elements) {
        String material = null;
        List<VpkPcfProperty> properties = new ArrayList<>();
        List<VpkPcfComponent> renderers = new ArrayList<>();
        List<VpkPcfComponent> initializers = new ArrayList<>();
        List<VpkPcfComponent> operators = new ArrayList<>();
        List<VpkPcfComponent> emitters = new ArrayList<>();
        List<VpkPcfComponent> children = new ArrayList<>();
        List<VpkPcfComponent> constraints = new ArrayList<>();
        List<VpkPcfComponent> forces = new ArrayList<>();
        for (Attr attr : element.attrs) {
            switch (attr.name) {
                case "material" -> material = attr.display;
                case "renderers" -> addComponents(renderers, attr, elements);
                case "initializers" -> addComponents(initializers, attr, elements);
                case "operators" -> addComponents(operators, attr, elements);
                case "emitters" -> addComponents(emitters, attr, elements);
                case "children" -> addComponents(children, attr, elements);
                case "constraints" -> addComponents(constraints, attr, elements);
                case "forces" -> addComponents(forces, attr, elements);
                default -> properties.add(new VpkPcfProperty(attr.name, attr.display));
            }
        }
        return new VpkPcfSystem(element.name, element.type, material, List.copyOf(properties),
                List.copyOf(renderers), List.copyOf(initializers), List.copyOf(operators),
                List.copyOf(emitters), List.copyOf(children), List.copyOf(constraints),
                List.copyOf(forces));
    }

    private static void addComponents(List<VpkPcfComponent> target, Attr attr,
                                      List<ElementMeta> elements) {
        if (attr.refs == null) {
            return;
        }
        for (int ref : attr.refs) {
            target.add(toComponent(ref, elements));
        }
    }

    private static VpkPcfComponent toComponent(int index, List<ElementMeta> elements) {
        if (index < 0 || index >= elements.size()) {
            return new VpkPcfComponent("(空引用)", "", "", List.of());
        }
        ElementMeta element = elements.get(index);
        String functionName = null;
        List<VpkPcfProperty> properties = new ArrayList<>();
        for (Attr attr : element.attrs) {
            if ("functionName".equals(attr.name)) {
                functionName = attr.display;
            } else if (attr.type == 0x01 && attr.refs != null && attr.refs.length == 1) {
                // 单个元素引用属性直接展示目标名称，避免出现冗长类型描述
                properties.add(new VpkPcfProperty(attr.name, attr.display));
            } else {
                properties.add(new VpkPcfProperty(attr.name, attr.display));
            }
        }
        if (functionName == null || functionName.isBlank()) {
            functionName = element.name;
        }
        return new VpkPcfComponent(element.name, element.type, functionName, List.copyOf(properties));
    }

    private static String fmtFloats(Reader reader, int dims) {
        StringBuilder builder = new StringBuilder("(");
        for (int i = 0; i < dims; i++) {
            if (i > 0) {
                builder.append(", ");
            }
            builder.append(fmtFloat(reader.readFloat()));
        }
        builder.append(")");
        return builder.toString();
    }

    private static String fmtFloat(float value) {
        if (Float.isNaN(value)) {
            return "NaN";
        }
        if (Float.isInfinite(value)) {
            return value > 0 ? "∞" : "-∞";
        }
        if (value == 0f) {
            return "0";
        }
        if (Math.abs(value) < 1_000_000_000f) {
            int asInt = (int) value;
            if (asInt == value) {
                return Integer.toString(asInt);
            }
        }
        String text = Float.toString(value);
        if (text.endsWith(".0")) {
            text = text.substring(0, text.length() - 2);
        }
        return text;
    }

    private static final class ElementMeta {
        String type;
        String name;
        final List<Attr> attrs = new ArrayList<>();
    }

    private static final class Attr {
        String name;
        int type;
        String display;
        int[] refs;
    }

    /** 小端二进制读取器，所有读取均做边界检查 */
    private static final class Reader {
        private final byte[] data;
        private int pos;

        Reader(byte[] data, int start) {
            this.data = data;
            this.pos = start;
        }

        int remaining() {
            return data.length - pos;
        }

        private void require(int bytes) {
            if (bytes < 0 || pos + bytes > data.length) {
                throw new IllegalArgumentException("文件数据不完整（偏移 " + pos + "）");
            }
        }

        int readU8() {
            require(1);
            return data[pos++] & 0xFF;
        }

        int readU16() {
            require(2);
            int value = (data[pos] & 0xFF) | ((data[pos + 1] & 0xFF) << 8);
            pos += 2;
            return value;
        }

        int readInt() {
            require(4);
            int value = (data[pos] & 0xFF) | ((data[pos + 1] & 0xFF) << 8)
                    | ((data[pos + 2] & 0xFF) << 16) | ((data[pos + 3] & 0xFF) << 24);
            pos += 4;
            return value;
        }

        float readFloat() {
            return Float.intBitsToFloat(readInt());
        }

        void skip(int bytes) {
            require(bytes);
            pos += bytes;
        }

        String readCString() {
            int start = pos;
            while (pos < data.length && data[pos] != 0) {
                pos++;
            }
            if (pos >= data.length) {
                throw new IllegalArgumentException("字符串缺少结束符");
            }
            String value = new String(data, start, pos - start, StandardCharsets.UTF_8);
            pos++; // 跳过 \0
            return value;
        }
    }
}