package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：BSP 世界模型包围盒。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class VpkBspBounds {

    private final double minX;
    private final double minY;
    private final double minZ;
    private final double maxX;
    private final double maxY;
    private final double maxZ;
}