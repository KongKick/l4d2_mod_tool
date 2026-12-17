package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 内 .nav 导航网格（L4D2 TerrorNavMesh v16 / subVersion 14）的只读预览结果。
 * 所属领域：vpk。
 * 边界：只描述解析结果，不持有 VPK 路径或磁盘状态。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * NAV 导航网格只读预览。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：列表只读使用，不在服务层缓存。
 */
@Getter
@AllArgsConstructor
public final class VpkNavPreview {

    /** VPK 内部路径 */
    private final String path;

    /** NAV 文件完整大小（字节） */
    private final long fileSize;

    /** NAV 主版本号，L4D2 为 16 */
    private final int formatVersion;

    /** NAV 子版本号，L4D2 TerrorNavMesh 为 14 */
    private final int subVersion;

    /** 是否解析成功 */
    private final boolean decodable;

    /** 无法解析时的原因说明；成功时为 null */
    private final String reason;

    /** 是否已经过 nav_analyze 分析 */
    private final boolean analyzed;

    /** L4D2 头部附带的导航名称（如 c1streets / default） */
    private final String navName;

    /** 调用点（Place）名称列表 */
    private final List<String> places;

    /** 区域总数 */
    private final int areaCount;

    /** 梯子总数 */
    private final int ladderCount;

    /** 隐藏点总数 */
    private final int hidingSpotCount;

    /** 有向连接边总数（四个方向连接目标之和） */
    private final int connectionCount;

    /** 没有任何连接的孤立区域数量 */
    private final int isolatedAreaCount;

    /** 区域明细是否因数量过多被截断 */
    private final boolean areasTruncated;

    /** 所有区域的坐标包围盒；无区域时为 null */
    private final VpkNavBounds bounds;

    /** 区域摘要列表（按文件原始顺序，最多 MAX_STORED_AREAS 个） */
    private final List<VpkNavArea> areas;

    /** 梯子列表 */
    private final List<VpkNavLadder> ladders;
}