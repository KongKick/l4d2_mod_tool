package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：解析 Left 4 Dead 2 的 .phy 物理碰撞文件，提取文件头、每个碰撞体的参数与编辑参数。
 * 所属领域：vpk。
 * 边界：只做内存字节解析，不读取文件、不写回文件。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkPhyInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkPhySolid;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * PHY 物理碰撞文件解码器。
 *
 * <p>格式（已用本地真实文件校准）：
 * <pre>
 * 文件头 16 字节：size（恒为 16）+ id + solidCount + checksum（与同名 .mdl 的校验值一致）
 * 之后每个碰撞体一条记录：int 数据长度 + 数据内容（以 "VPHY" 开头，内容是引擎私有的压缩碰撞网格）
 * 全部碰撞体之后是一段可读文本，以 0 结尾：
 *   solid { "index" "0" "name" "w_katana_phys" "mass" "20" "surfaceprop" "sword" ... }
 *   solid { "index" "1" ... }
 *   editparams { "rootname" "" "totalmass" "20" }
 * </pre>
 * 碰撞网格本体是引擎私有的 IVPS 格式，这里不解析；参数取自末尾的文本段。
 *
 * <p>解析失败不向上层抛异常，返回 decodable=false 的结果并附带原因。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkPhyDecoder {

    private static final int HEADER_BYTES = 16;
    private static final int MAX_SOLIDS = 256;

    private VpkPhyDecoder() {
    }

    /**
     * 解析 PHY 字节内容。
     *
     * @param path VPK 内部路径（仅写入结果用于前端关联）
     * @param data PHY 文件完整字节
     * @return 只读信息；无法解析时 decodable=false 且 reason 给出原因
     */
    public static VpkPhyInfo decode(String path, byte[] data) {
        if (data == null || data.length < HEADER_BYTES) {
            return invalid(path, data == null ? 0 : data.length, "PHY 文件过短，缺少完整文件头");
        }
        try {
            int headerSize = i32(data, 0);
            int id = i32(data, 4);
            int solidCount = i32(data, 8);
            long checksum = Integer.toUnsignedLong(i32(data, 12));
            if (headerSize < HEADER_BYTES || headerSize > data.length) {
                return invalid(path, data.length, "PHY 文件头长度异常：" + headerSize);
            }
            if (solidCount < 0 || solidCount > MAX_SOLIDS) {
                return invalid(path, data.length, "碰撞体数量异常：" + solidCount);
            }

            // ---- 逐个跳过碰撞体记录，记下每条的长度 ----
            int[] lengths = new int[solidCount];
            int cursor = headerSize;
            for (int i = 0; i < solidCount; i++) {
                if (cursor + 4 > data.length) {
                    return invalid(path, data.length, "碰撞体记录在偏移 " + cursor + " 处提前结束");
                }
                int length = i32(data, cursor);
                if (length < 0 || cursor + 4L + length > data.length) {
                    return invalid(path, data.length, "碰撞体 " + i + " 的数据长度异常：" + length);
                }
                lengths[i] = length;
                cursor += 4 + length;
            }

            // ---- 文件末尾的可读参数文本 ----
            List<KeyValuesParser.Node> solidBlocks = new ArrayList<>();
            KeyValuesParser.Node editParams = null;
            String text = textBlock(data, cursor);
            if (!text.isEmpty()) {
                int from = 0;
                while (true) {
                    int[] range = blockRange(text, from);
                    if (range == null) {
                        break;
                    }
                    // 名称可能带引号（"solid" {），统一去掉
                    String keyword = text.substring(range[0], range[2]).replace("\"", "").trim();
                    String body = text.substring(range[2] + 1, range[1]);
                    KeyValuesParser.Node node = KeyValuesParser.parse(
                            (keyword + " {" + body + "}").getBytes(StandardCharsets.UTF_8)).children().iterator().next();
                    if ("solid".equalsIgnoreCase(keyword)) {
                        solidBlocks.add(node);
                    } else if ("editparams".equalsIgnoreCase(keyword)) {
                        editParams = node;
                    }
                    from = range[1] + 1;
                }
            }

            List<VpkPhySolid> solids = new ArrayList<>(solidCount);
            for (int i = 0; i < solidCount; i++) {
                KeyValuesParser.Node block = i < solidBlocks.size() ? solidBlocks.get(i) : null;
                solids.add(toSolid(i, lengths[i], block));
            }
            Double totalMass = editParams == null ? null : number(editParams, "totalmass");
            String rootName = editParams == null ? null : value(editParams, "rootname");
            return new VpkPhyInfo(path, data.length, headerSize, id, solidCount, checksum,
                    true, null, totalMass, rootName, Collections.unmodifiableList(solids));
        } catch (RuntimeException ex) {
            String message = ex.getMessage();
            return invalid(path, data.length, "解析 PHY 失败："
                    + (message == null || message.isBlank() ? "文件结构不符合预期" : message));
        }
    }

    private static VpkPhySolid toSolid(int index, int length, KeyValuesParser.Node block) {
        String name = block == null ? null : value(block, "name");
        return new VpkPhySolid(index, name == null ? "solid_" + index : name, length,
                block == null ? null : number(block, "mass"),
                block == null ? null : value(block, "surfaceprop"),
                block == null ? null : number(block, "damping"),
                block == null ? null : number(block, "rotdamping"),
                block == null ? null : number(block, "inertia"),
                block == null ? null : number(block, "volume"));
    }

    /** 取从 start 到第一个 0 字节之间的文本；不是文本内容时返回空串 */
    private static String textBlock(byte[] data, int start) {
        if (start >= data.length) {
            return "";
        }
        int end = start;
        while (end < data.length && data[end] != 0) {
            end++;
        }
        return new String(data, start, end - start, StandardCharsets.ISO_8859_1);
    }

    /**
     * 从 from 起查找下一个 {@code 名称 { ... } } 块。
     *
     * @return {块起始, 块结束（含右花括号）, 左花括号位置}；找不到时返回 null
     */
    private static int[] blockRange(String text, int from) {
        int open = -1;
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                int close = text.indexOf('"', i + 1);
                if (close < 0) {
                    return null;
                }
                i = close;
            } else if (c == '/' && i + 1 < text.length() && text.charAt(i + 1) == '/') {
                int eol = text.indexOf('\n', i);
                if (eol < 0) {
                    return null;
                }
                i = eol;
            } else if (c == '{') {
                open = i;
                break;
            }
        }
        if (open < 0) {
            return null;
        }
        int depth = 1;
        for (int i = open + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') {
                int close = text.indexOf('"', i + 1);
                if (close < 0) {
                    return null;
                }
                i = close;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return new int[]{from, i, open};
            }
        }
        return null;
    }

    private static String value(KeyValuesParser.Node node, String key) {
        KeyValuesParser.Node child = node.child(key);
        return child == null || child.value() == null ? null : child.value();
    }

    private static Double number(KeyValuesParser.Node node, String key) {
        String value = value(node, key);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static VpkPhyInfo invalid(String path, long fileSize, String reason) {
        return new VpkPhyInfo(path, fileSize, 0, 0, 0, 0, false, reason, null, null, Collections.emptyList());
    }

    private static int i32(byte[] data, int offset) {
        if (offset < 0 || offset + 4 > data.length) {
            throw new IllegalArgumentException("数据在偏移 " + offset + " 处越界");
        }
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }
}
