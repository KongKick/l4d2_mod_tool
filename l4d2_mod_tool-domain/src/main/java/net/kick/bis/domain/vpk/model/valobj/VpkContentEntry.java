package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 内部单个条目的只读摘要，供「浏览内容」树形列表使用。
 * 所属领域：vpk。
 * 数据来源：VpkArchive 解析出的目录树，不读取条目正文。
 * 边界：只描述容器内路径与大小，不理解 Mod 业务语义。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * VPK 内部条目摘要。
 *
 * <p>生命周期：单次浏览请求内的不可变值对象。
 * 线程安全：字段 final，可安全共享。
 */
@Getter
@AllArgsConstructor
public final class VpkContentEntry {

    /** VPK 内部相对路径，统一使用 / 分隔 */
    private final String path;

    /** 条目完整长度（preload + 数据段），单位字节 */
    private final long sizeBytes;

    /** 是否位于外部归档（xxx_001.vpk），外部条目当前只展示、不读取 */
    private final boolean external;
}