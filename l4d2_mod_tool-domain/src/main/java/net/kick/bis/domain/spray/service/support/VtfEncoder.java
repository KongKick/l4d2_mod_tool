package net.kick.bis.domain.spray.service.support;

/*
 * 文件职责：极简 VTF 7.1 编码器，把原始 RGBA 像素写成单帧、无 mipmap 的 VTF 文件字节。
 * 所属层：本地服务层的纯工具类（无 Spring 依赖），仅被 SprayService 使用。
 * 关键依赖：java.nio.ByteBuffer（小端）。
 * 数据流：width/height/RGBA 字节 → 64 字节头 + 像素数据 → byte[]。
 */

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * 最小 VTF 7.1 写入器：单帧、RGBA8888。
 *
 * <p>目前只用于喷漆：正方形、无 mipmap，Source 可直接读取。
 *
 * <p>生命周期：不可实例化的工具类（private 构造器），只有静态方法。
 * 线程安全：无状态，所有缓冲区均为方法内局部变量，可并发调用。
 *
 * <p>持有的可变状态：无（常量均为 static final）。
 */
public final class VtfEncoder {

    /** IMAGE_FORMAT_RGBA8888 */
    public static final int FORMAT_RGBA8888 = 0;
    /** IMAGE_FORMAT_DXT1 */
    private static final int LOW_RES_FORMAT_DXT1 = 13;

    private VtfEncoder() {
    }

    /**
     * 按 VTF 7.1 头部布局拼接 64 字节头 + 原始 RGBA 数据，返回完整文件字节。
     *
     * @param width  像素宽
     * @param height 像素高
     * @param rgba   长度为 width * height * 4，顺序 R,G,B,A
     * @return 完整 VTF 文件内容
     * @throws IllegalArgumentException 尺寸非正或 RGBA 长度不匹配
     * 副作用：无（纯内存计算，不写文件）
     */
    public static byte[] encodeRgba(int width, int height, byte[] rgba) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("VTF 尺寸无效");
        }
        if (rgba == null || rgba.length != width * height * 4) {
            throw new IllegalArgumentException("RGBA 数据长度与尺寸不匹配");
        }

        ByteBuffer buffer = ByteBuffer.allocate(64 + rgba.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put("VTF\0".getBytes(StandardCharsets.ISO_8859_1));
        buffer.putInt(7);   // version major
        buffer.putInt(1);   // version minor
        buffer.putInt(64);  // header size
        buffer.putShort((short) width);
        buffer.putShort((short) height);
        buffer.put((byte) 12);  // flags 低字节：CLAMPS | CLAMPT
        buffer.put((byte) 35);  // flags 次字节：HINT_DXT5 | TRILINEAR | POINTSAMPLE
        buffer.put((byte) 0);
        buffer.put((byte) 0);
        buffer.putShort((short) 1); // frames
        buffer.putShort((short) 0); // first frame
        buffer.put(new byte[4]);    // padding0
        buffer.putFloat(0f);
        buffer.putFloat(0f);
        buffer.putFloat(0f);        // reflectivity
        buffer.put(new byte[4]);    // padding1
        buffer.putFloat(0f);        // bump scale
        buffer.putInt(FORMAT_RGBA8888);
        buffer.put((byte) 1);       // mipmap count
        buffer.putInt(LOW_RES_FORMAT_DXT1);
        buffer.put((byte) 0);       // low res width（0 表示不写低清图）
        buffer.put((byte) 0);       // low res height
        buffer.put((byte) 1);       // padding
        buffer.put(rgba);
        return buffer.array();
    }
}
