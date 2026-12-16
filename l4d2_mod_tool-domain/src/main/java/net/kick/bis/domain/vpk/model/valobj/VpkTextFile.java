package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 内文本条目的解码结果，保留编码与换行方式，供预览和编辑后按原样写回。
 * 所属领域：vpk。
 * 数据来源：VpkArchive 读取原始字节后由 VpkTextCodec 解码。
 * 边界：只承载文本；二进制条目不会构造本对象。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * VPK 文本条目。
 *
 * <p>生命周期：单次预览/编辑请求内的不可变值对象。
 * 线程安全：字段 final，可安全传递。
 */
@Getter
@AllArgsConstructor
public final class VpkTextFile {

    /** 条目完整路径 */
    private final String path;

    /** 统一为 LF 的文本内容；保存时按 newline 还原换行 */
    private final String content;

    /** 原始编码：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030 */
    private final String encoding;

    /** 原始换行方式：crlf / lf */
    private final String newline;

    /** 条目完整长度，单位字节 */
    private final long sizeBytes;

    /** 是否因为预览上限只返回了开头一段；截断内容不建议直接编辑 */
    private final boolean truncated;
}