package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 内 .pcf 粒子文件的只读结构预览结果。
 * 所属领域：vpk。
 * 边界：只描述解析结果，不持有 VPK 路径或磁盘状态。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * PCF（二进制 DMX 4 / pcf 2）只读结构预览。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：列表只读使用，不在服务层缓存。
 */
@Getter
@AllArgsConstructor
public final class VpkPcfPreview {

    /** VPK 内部路径 */
    private final String path;

    /** DMX 二进制编码版本号，例如 4 */
    private final int encodingVersion;

    /** DMX 格式名称与版本，例如 "pcf 2" */
    private final String formatLabel;

    /** DMX 中元素总数 */
    private final int elementCount;

    /** 解析出的粒子系统数量 */
    private final int systemCount;

    /** 是否解析成功 */
    private final boolean decodable;

    /** 无法解析时的原因说明；成功时为 null */
    private final String reason;

    /** 粒子系统定义列表 */
    private final List<VpkPcfSystem> systems;
}