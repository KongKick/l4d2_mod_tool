package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：NAV 导航网格的整体包围盒。
 * 所属领域：vpk。
 * 边界：只描述坐标范围，不携带文件状态。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class VpkNavBounds {

    private final double minX;
    private final double minY;
    private final double minZ;
    private final double maxX;
    private final double maxY;
    private final double maxZ;
}