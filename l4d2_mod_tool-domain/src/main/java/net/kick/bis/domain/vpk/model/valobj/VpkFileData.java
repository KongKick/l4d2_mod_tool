package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 单个条目的原始字节读取结果，供图片/二进制预览接口返回。
 * 所属领域：vpk。
 * 数据来源：VpkArchive 按 offset 读取，不写临时文件。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * VPK 条目原始字节。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：data 只读使用，不在服务层缓存。
 */
@Getter
@AllArgsConstructor
public final class VpkFileData {

    /** 条目完整路径 */
    private final String path;

    /** 实际返回的字节（可能因为 maxBytes 被截断） */
    private final byte[] data;

    /** 条目完整长度，单位字节 */
    private final long sizeBytes;

    /** 本次返回是否只包含开头一段 */
    private final boolean truncated;
}