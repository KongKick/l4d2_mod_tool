package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：把解码后的模型 LOD0 网格编码成前端可直接读取的二进制数据。
 * 所属领域：vpk。
 * 关键依赖：仅 JDK（ByteBuffer），不依赖 Spring。
 * 边界：只做内存编码，不读盘、不写盘。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 模型网格二进制编码（小端序）。
 *
 * <p>前端用 DataView / Float32Array 直接按偏移读取，避免把几十万个顶点放进 JSON：
 * <pre>
 * 偏移   类型       含义
 * 0      char[4]    标识 "L4MM"
 * 4      uint16     格式版本，当前为 1
 * 6      uint16     单个顶点的字节数，当前为 32
 * 8      uint32     顶点总数
 * 12     uint32     索引总数
 * 16     uint32     三角形总数
 * 20     float[6]   包围盒 minX minY minZ maxX maxY maxZ
 * 44     —          顶点数据：每个顶点 8 个 float（位置 xyz、法线 xyz、UV）
 * 44+32×顶点数  —   索引数据：uint32，每 3 个构成一个三角形
 * </pre>
 * 索引相对所属网格自己的顶点块编号，使用时要加上该网格的 vertexOffset（见预览元信息）。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkModelMeshCodec {

    /** 文件头字节数 */
    public static final int HEADER_BYTES = 44;
    /** 单个顶点的字节数（8 个 float） */
    public static final int VERTEX_STRIDE_BYTES = 32;
    private static final int FORMAT_VERSION = 1;
    private static final int VVD_VERTEX_BYTES = 48;
    private static final int VVD_VERTEX_POS = 16;
    private static final int VVD_VERTEX_NORMAL = 28;
    private static final int VVD_VERTEX_UV = 40;

    private VpkModelMeshCodec() {
    }

    /**
     * 编码 LOD0 网格。
     *
     * @param result 解码成功的模型
     * @return 二进制数据
     * @throws IllegalArgumentException 模型没有可编码的网格时抛出
     */
    public static byte[] encode(VpkModelDecoder.Result result) {
        VpkModelPreview preview = result.preview();
        if (!result.decodable() || result.geometries().isEmpty()) {
            throw new IllegalArgumentException(preview.getReason() == null
                    ? "模型没有可显示的网格" : preview.getReason());
        }
        int indexCount = 0;
        for (VpkModelDecoder.Geometry geometry : result.geometries()) {
            indexCount += geometry.localIndices().length;
        }
        long totalBytes = (long) HEADER_BYTES + (long) preview.getVertexCount() * VERTEX_STRIDE_BYTES
                + (long) indexCount * 4L;
        if (totalBytes > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("模型网格数据过大，暂不支持预览");
        }
        ByteBuffer buffer = ByteBuffer.allocate((int) totalBytes).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(new byte[]{'L', '4', 'M', 'M'});
        buffer.putShort((short) FORMAT_VERSION);
        buffer.putShort((short) VERTEX_STRIDE_BYTES);
        buffer.putInt(preview.getVertexCount());
        buffer.putInt(indexCount);
        buffer.putInt(preview.getTriangleCount());
        buffer.putFloat((float) preview.getMinX());
        buffer.putFloat((float) preview.getMinY());
        buffer.putFloat((float) preview.getMinZ());
        buffer.putFloat((float) preview.getMaxX());
        buffer.putFloat((float) preview.getMaxY());
        buffer.putFloat((float) preview.getMaxZ());

        byte[] vvd = result.vvd();
        // 布局约定：全部网格的顶点连续写在前面，全部网格的索引连续写在后面；
        // 不能按网格交替写入，否则第二个网格起的位置会被当成顶点读取，多材质模型显示会错乱
        for (VpkModelDecoder.Geometry geometry : result.geometries()) {
            int count = geometry.mesh().getVertexCount();
            for (int i = 0; i < count; i++) {
                int offset = result.vertexOffset(geometry.vertexBase() + i);
                putFinite(buffer, vvd, offset + VVD_VERTEX_POS);
                putFinite(buffer, vvd, offset + VVD_VERTEX_POS + 4);
                putFinite(buffer, vvd, offset + VVD_VERTEX_POS + 8);
                putFinite(buffer, vvd, offset + VVD_VERTEX_NORMAL);
                putFinite(buffer, vvd, offset + VVD_VERTEX_NORMAL + 4);
                putFinite(buffer, vvd, offset + VVD_VERTEX_NORMAL + 8);
                putFinite(buffer, vvd, offset + VVD_VERTEX_UV);
                putFinite(buffer, vvd, offset + VVD_VERTEX_UV + 4);
            }
        }
        for (VpkModelDecoder.Geometry geometry : result.geometries()) {
            for (int index : geometry.localIndices()) {
                buffer.putInt(index);
            }
        }
        return buffer.array();
    }

    /** 非有限浮点数（NaN / Infinity）写成 0，避免前端 GPU 缓冲区出现非法数据 */
    private static void putFinite(ByteBuffer buffer, byte[] data, int offset) {
        float value = Float.intBitsToFloat((data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24));
        buffer.putFloat(Float.isFinite(value) ? value : 0f);
    }

    /** 供 OBJ 导出复用：VVD 单个顶点的字节数 */
    static int vvdVertexBytes() {
        return VVD_VERTEX_BYTES;
    }
}
