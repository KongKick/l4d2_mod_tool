package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：一次「浏览内容」请求的聚合结果：版本、统计、可编辑性与扁平条目列表。
 * 所属领域：vpk。
 * 数据来源：VpkArchive 目录树。
 * 边界：不返回文件正文；前端负责按 path 建立目录树。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * VPK 内容摘要。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：字段 final，entries 为不可变列表视图。
 */
@Getter
@AllArgsConstructor
public final class VpkContent {

    /** VPK 格式版本（1 或 2） */
    private final int version;

    /** 目录树中的条目总数（即使 truncated=true 也是完整数量） */
    private final int fileCount;

    /** 全部条目总大小，单位字节 */
    private final long totalBytes;

    /** 当前是否允许进入编辑会话；v2 / 多卷 VPK 暂不支持 */
    private final boolean editable;

    /** 不允许编辑时的原因；可编辑时为 null */
    private final String editBlockedReason;

    /** 是否因为条目过多只返回了前一部分 */
    private final boolean truncated;

    /** 扁平条目列表；path 已包含完整目录，前端据此建树 */
    private final List<VpkContentEntry> entries;
}