package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：NAV 导航网格中的梯子条目只读摘要。
 * 所属领域：vpk。
 * 边界：只描述梯子的端点与关联区域，不参与编辑。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class VpkNavLadder {

    private final long id;
    private final double width;
    private final double length;

    private final double topX;
    private final double topY;
    private final double topZ;
    private final double bottomX;
    private final double bottomY;
    private final double bottomZ;

    /** 梯子朝向（NavDirType：0 北 / 1 东 / 2 南 / 3 西） */
    private final int direction;

    private final long topForwardArea;
    private final long topLeftArea;
    private final long topRightArea;
    private final long topBehindArea;
    private final long bottomArea;
}