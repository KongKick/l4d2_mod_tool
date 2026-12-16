package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 内 .vtf 贴图解码头信息与 PNG 预览结果。
 * 所属领域：vpk。
 * 边界：只描述解码结果，不持有 VPK 路径或磁盘状态。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * VTF 贴图预览结果。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：imagePng 只读使用，不在服务层缓存。
 */
@Getter
@AllArgsConstructor
public final class VpkVtfPreview {

    /** VPK 内部路径 */
    private final String path;

    /** 贴图宽度（像素） */
    private final int width;

    /** 贴图高度（像素） */
    private final int height;

    /** VTF 高分辨率图像格式枚举值 */
    private final int formatCode;

    /** 格式名称，例如 DXT1 / DXT5 / BGRA8888 */
    private final String formatName;

    /** mipmap 层数 */
    private final int mipmapCount;

    /** 帧数（动图为多帧） */
    private final int frames;

    /** VTF flags 位掩码 */
    private final long flags;

    /** 是否成功解码出 PNG */
    private final boolean decodable;

    /** 无法解码时的原因说明；可解码时为 null */
    private final String reason;

    /** 最高分辨率 mipmap 解码后的 PNG 字节；无法解码时为 null */
    private final byte[] imagePng;
}