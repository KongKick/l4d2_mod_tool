package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：解析 Left 4 Dead 2 的 .nav 导航网格（TerrorNavMesh v16 / subVersion 14）。
 * 所属领域：vpk。
 * 边界：只做内存字节解析与摘要提取，不读取文件、不写回文件。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkNavArea;
import net.kick.bis.domain.vpk.model.valobj.VpkNavBounds;
import net.kick.bis.domain.vpk.model.valobj.VpkNavLadder;
import net.kick.bis.domain.vpk.model.valobj.VpkNavPreview;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * L4D2 NAV 解码器。
 *
 * <p>格式要点（与 Valve Developer Community 基础格式的差异，均已通过真实地图文件校验）：
 * 1. 区域数组前：isAnalyzed(1B) + PLACES(u16 数量，每项 u16 长度 + 内容) + hasUnnamedAreas(1B)
 *    + L4D2 自定义的 null 结尾 navName + u16 保留位 + areaCount(u32)；
 * 2. 每个区域尾部：areaBindCount(u32) + L4D2 扩展标记(u32) + 未知 u16 + 可见区域列表(u32 数量，
 *    每项 u32 索引 + u8 属性) + inheritVisibilityFromAreaID(u32)；
 * 3. 末尾梯子记录固定 60 字节（无 bDangling 字节），之后还有 4 字节尾部保留数据。
 *
 * <p>解析失败不抛异常给上层，返回 decodable=false 的预览对象并附带原因。
 */
public final class VpkNavDecoder {

    private static final int MAGIC = 0xFEEDFACE;
    private static final int SUPPORTED_VERSION = 16;
    private static final int SUPPORTED_SUB_VERSION = 14;
    private static final int MAX_PLACES = 2048;
    private static final int MAX_PLACE_NAME_BYTES = 512;
    private static final int MAX_NAME_LENGTH = 256;
    private static final int MAX_AREA_COUNT = 200_000;
    private static final int MAX_STORED_AREAS = 20_000;
    private static final int MAX_CONNECTION_PER_DIRECTION = 4096;
    private static final int MAX_ENCOUNTER_PATHS = 4096;
    private static final int MAX_LADDER_SEQUENCE = 16_384;
    private static final int MAX_VISIBILITY_PER_AREA = 50_000;
    private static final int MAX_LADDER_COUNT = 50_000;
    private static final int MAX_STORED_LADDERS = 2_000;
    private static final int LADDER_RECORD_SIZE = 60;

    private VpkNavDecoder() {
    }

    /**
     * 解析 NAV 字节内容。
     *
     * @param path  VPK 内部路径（仅写入结果用于前端关联）
     * @param data  NAV 文件完整字节
     * @return 只读预览；无法解析时 decodable=false 且 reason 给出原因
     */
    public static VpkNavPreview decode(String path, byte[] data) {
        if (data == null || data.length < 20) {
            return invalid(path, data == null ? 0 : data.length, 0, 0, "NAV 文件过短，缺少完整文件头");
        }
        Cursor cursor = new Cursor(data);
        try {
            int magic = cursor.i32();
            int version = cursor.i32();
            int subVersion = cursor.i32();
            cursor.i32(); // bspSize：对应 BSP 文件大小，仅作文件头字段跳过
            if (magic != MAGIC) {
                return invalid(path, data.length, version, subVersion,
                        String.format("不是有效的 NAV 文件（magic=0x%08X，应为 0xFEEDFACE）", magic));
            }
            if (version != SUPPORTED_VERSION || subVersion != SUPPORTED_SUB_VERSION) {
                return invalid(path, data.length, version, subVersion,
                        String.format("仅支持 L4D2 NAV v%d.%d，当前文件为 v%d.%d",
                                SUPPORTED_VERSION, SUPPORTED_SUB_VERSION, version, subVersion));
            }

            boolean analyzed = cursor.u8() != 0;

            // PLACES 调用点表
            int placeCount = cursor.u16();
            if (placeCount > MAX_PLACES) {
                throw new IllegalArgumentException("调用点数量异常：" + placeCount);
            }
            List<String> places = new ArrayList<>(placeCount);
            for (int i = 0; i < placeCount; i++) {
                int length = cursor.u16();
                if (length > MAX_PLACE_NAME_BYTES) {
                    throw new IllegalArgumentException("调用点名称过长：" + length);
                }
                byte[] raw = cursor.bytes(length);
                int end = 0;
                while (end < raw.length && raw[end] != 0) {
                    end++;
                }
                places.add(new String(raw, 0, end, StandardCharsets.UTF_8));
            }
            cursor.u8(); // hasUnnamedAreas

            String navName = cursor.cstring(MAX_NAME_LENGTH);
            cursor.skip(2); // L4D2 保留的 u16（真实文件恒为 0）

            long rawAreaCount = cursor.u32();
            if (rawAreaCount > MAX_AREA_COUNT) {
                throw new IllegalArgumentException("导航区域数量异常：" + rawAreaCount);
            }
            int areaCount = (int) rawAreaCount;

            List<VpkNavArea> areas = new ArrayList<>(Math.min(areaCount, MAX_STORED_AREAS));
            long totalHidingSpots = 0;
            long totalConnections = 0;
            int isolatedAreas = 0;
            boolean areasTruncated = false;
            double minX = Double.POSITIVE_INFINITY;
            double minY = Double.POSITIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            double maxZ = Double.NEGATIVE_INFINITY;

            for (int areaIndex = 0; areaIndex < areaCount; areaIndex++) {
                long id = cursor.u32();
                long attributes = cursor.u32();

                float nwX = finiteFloat(cursor, "NW.x");
                float nwY = finiteFloat(cursor, "NW.y");
                float nwZ = finiteFloat(cursor, "NW.z");
                float seX = finiteFloat(cursor, "SE.x");
                float seY = finiteFloat(cursor, "SE.y");
                float seZ = finiteFloat(cursor, "SE.z");
                float neZ = finiteFloat(cursor, "NE.z");
                float swZ = finiteFloat(cursor, "SW.z");

                // 四个方向的连接：只统计数量与方向掩码，跳过目标 ID 列表
                int connectionCount = 0;
                int connectionMask = 0;
                for (int dir = 0; dir < 4; dir++) {
                    long rawCount = cursor.u32();
                    if (rawCount > MAX_CONNECTION_PER_DIRECTION) {
                        throw new IllegalArgumentException("区域 " + id + " 连接数量异常：" + rawCount);
                    }
                    int count = (int) rawCount;
                    if (count > 0) {
                        connectionCount += count;
                        connectionMask |= 1 << dir;
                    }
                    cursor.skip(4L * count);
                }
                totalConnections += connectionCount;
                if (connectionCount == 0) {
                    isolatedAreas++;
                }

                // 隐藏点：u32 id + 3f 坐标 + u8 属性 = 17 字节
                int hidingSpotCount = cursor.u8();
                totalHidingSpots += hidingSpotCount;
                cursor.skip(17L * hidingSpotCount);

                // 遭遇路径（L4D2 通常为 0，按基础格式完整跳过）
                long encounterPathCount = cursor.u32();
                if (encounterPathCount > MAX_ENCOUNTER_PATHS) {
                    throw new IllegalArgumentException("区域 " + id + " 遭遇路径数量异常：" + encounterPathCount);
                }
                for (long i = 0; i < encounterPathCount; i++) {
                    cursor.skip(10); // entryArea(u32) + entryDir(u8) + destArea(u32) + destDir(u8)
                    int spotCount = cursor.u8();
                    cursor.skip(5L * spotCount);
                }

                int placeId = cursor.u16();

                // 两段梯子连接序列：u32 数量 + 每项 u32
                for (int i = 0; i < 2; i++) {
                    long ladderCount = cursor.u32();
                    if (ladderCount > MAX_LADDER_SEQUENCE) {
                        throw new IllegalArgumentException("区域 " + id + " 梯子序列长度异常：" + ladderCount);
                    }
                    cursor.skip(4L * ladderCount);
                }

                cursor.skip(8);  // earliestOccupyTimes[2]（float）
                cursor.skip(16); // lightIntensity[4]（float）

                long spawnFlags = cursor.u32(); // L4D2 区域扩展属性（BATTLEFIELD / FINALE / CHECKPOINT 等）
                cursor.skip(2); // 未知 u16（真实文件为 0）

                // 可见区域列表：u32 数量 + 每项 (u32 索引 + u8 属性)
                long visibilityCount = cursor.u32();
                if (visibilityCount > MAX_VISIBILITY_PER_AREA) {
                    throw new IllegalArgumentException("区域 " + id + " 可见区域数量异常：" + visibilityCount);
                }
                cursor.skip(5L * visibilityCount);
                cursor.u32(); // inheritVisibilityFromAreaID

                double ax1 = Math.min(nwX, seX);
                double ax2 = Math.max(nwX, seX);
                double ay1 = Math.min(nwY, seY);
                double ay2 = Math.max(nwY, seY);
                double avgZ = (nwZ + seZ + neZ + swZ) / 4.0;
                double areaMinZ = Math.min(Math.min(nwZ, seZ), Math.min(neZ, swZ));
                double areaMaxZ = Math.max(Math.max(nwZ, seZ), Math.max(neZ, swZ));

                if (ax1 < minX) minX = ax1;
                if (ay1 < minY) minY = ay1;
                if (areaMinZ < minZ) minZ = areaMinZ;
                if (ax2 > maxX) maxX = ax2;
                if (ay2 > maxY) maxY = ay2;
                if (areaMaxZ > maxZ) maxZ = areaMaxZ;

                if (areaIndex < MAX_STORED_AREAS) {
                    areas.add(new VpkNavArea(
                            id,
                            round2(ax1), round2(ay1), round2(ax2), round2(ay2),
                            round2(avgZ),
                            attributes,
                            spawnFlags,
                            connectionCount,
                            connectionMask,
                            hidingSpotCount,
                            placeId
                    ));
                } else {
                    areasTruncated = true;
                }
            }

            // 梯子数组：L4D2 每条记录固定 60 字节
            long rawLadderCount = cursor.u32();
            if (rawLadderCount > MAX_LADDER_COUNT) {
                throw new IllegalArgumentException("梯子数量异常：" + rawLadderCount);
            }
            int ladderCount = (int) rawLadderCount;
            List<VpkNavLadder> ladders = new ArrayList<>(Math.min(ladderCount, MAX_STORED_LADDERS));
            for (int i = 0; i < ladderCount; i++) {
                cursor.require(LADDER_RECORD_SIZE);
                if (i < MAX_STORED_LADDERS) {
                    long ladderId = cursor.u32();
                    float width = finiteFloat(cursor, "梯子宽度");
                    float topX = finiteFloat(cursor, "梯子顶点 X");
                    float topY = finiteFloat(cursor, "梯子顶点 Y");
                    float topZ = finiteFloat(cursor, "梯子顶点 Z");
                    float bottomX = finiteFloat(cursor, "梯子底点 X");
                    float bottomY = finiteFloat(cursor, "梯子底点 Y");
                    float bottomZ = finiteFloat(cursor, "梯子底点 Z");
                    float length = finiteFloat(cursor, "梯子长度");
                    int direction = (int) cursor.u32();
                    long topForward = cursor.u32();
                    long topLeft = cursor.u32();
                    long topRight = cursor.u32();
                    long topBehind = cursor.u32();
                    long bottomArea = cursor.u32();
                    ladders.add(new VpkNavLadder(
                            ladderId,
                            round2(width), round2(length),
                            round2(topX), round2(topY), round2(topZ),
                            round2(bottomX), round2(bottomY), round2(bottomZ),
                            direction,
                            topForward, topLeft, topRight, topBehind, bottomArea
                    ));
                } else {
                    cursor.skip(LADDER_RECORD_SIZE);
                }
            }

            VpkNavBounds bounds = areaCount > 0
                    ? new VpkNavBounds(
                    round2(minX), round2(minY), round2(minZ),
                    round2(maxX), round2(maxY), round2(maxZ))
                    : null;

            return new VpkNavPreview(
                    path,
                    data.length,
                    version,
                    subVersion,
                    true,
                    null,
                    analyzed,
                    navName,
                    Collections.unmodifiableList(places),
                    areaCount,
                    ladderCount,
                    (int) Math.min(Integer.MAX_VALUE, totalHidingSpots),
                    (int) Math.min(Integer.MAX_VALUE, totalConnections),
                    isolatedAreas,
                    areasTruncated,
                    bounds,
                    Collections.unmodifiableList(areas),
                    Collections.unmodifiableList(ladders)
            );
        } catch (RuntimeException ex) {
            String message = ex.getMessage();
            if (message == null || message.isBlank()) {
                message = "NAV 数据在偏移 " + cursor.position() + " 处提前结束或结构不符合预期";
            }
            int version = readIntQuietly(data, 4, 0);
            int subVersion = readIntQuietly(data, 8, 0);
            return invalid(path, data.length, version, subVersion, "解析 NAV 失败：" + message);
        }
    }

    private static VpkNavPreview invalid(String path, long fileSize, int version, int subVersion, String reason) {
        return new VpkNavPreview(
                path,
                fileSize,
                version,
                subVersion,
                false,
                reason,
                false,
                null,
                Collections.emptyList(),
                0,
                0,
                0,
                0,
                0,
                false,
                null,
                Collections.emptyList(),
                Collections.emptyList()
        );
    }

    private static float finiteFloat(Cursor cursor, String label) {
        float value = cursor.f32();
        if (!Float.isFinite(value) || Math.abs(value) > 10_000_000f) {
            throw new IllegalArgumentException(label + " 不是有效坐标：" + value);
        }
        return value;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static int readIntQuietly(byte[] data, int offset, int fallback) {
        if (data == null || offset < 0 || offset + 4 > data.length) {
            return fallback;
        }
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }

    /** 小端字节游标：越界统一切换为带偏移信息的 IllegalArgumentException */
    private static final class Cursor {

        private final byte[] data;
        private int pos;

        private Cursor(byte[] data) {
            this.data = data;
        }

        private int position() {
            return pos;
        }

        private void require(long length) {
            if (length < 0 || pos + length > data.length) {
                throw new IllegalArgumentException("数据在偏移 " + pos + " 处提前结束（需要 " + length + " 字节）");
            }
        }

        private void skip(long length) {
            require(length);
            pos += (int) length;
        }

        private byte[] bytes(int length) {
            require(length);
            byte[] out = new byte[length];
            System.arraycopy(data, pos, out, 0, length);
            pos += length;
            return out;
        }

        private int u8() {
            require(1);
            return data[pos++] & 0xFF;
        }

        private int u16() {
            require(2);
            int value = (data[pos] & 0xFF) | ((data[pos + 1] & 0xFF) << 8);
            pos += 2;
            return value;
        }

        private int i32() {
            require(4);
            int value = (data[pos] & 0xFF)
                    | ((data[pos + 1] & 0xFF) << 8)
                    | ((data[pos + 2] & 0xFF) << 16)
                    | ((data[pos + 3] & 0xFF) << 24);
            pos += 4;
            return value;
        }

        private long u32() {
            return Integer.toUnsignedLong(i32());
        }

        private float f32() {
            return Float.intBitsToFloat(i32());
        }

        private String cstring(int maxLength) {
            int start = pos;
            int limit = Math.min(data.length, start + maxLength);
            for (int i = start; i < limit; i++) {
                if (data[i] == 0) {
                    String value = new String(data, start, i - start, StandardCharsets.UTF_8);
                    pos = i + 1;
                    return value;
                }
            }
            throw new IllegalArgumentException("字符串在偏移 " + start + " 处缺少终止符");
        }
    }
}