package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：NAV 导航网格中的单个导航区域（矩形）的只读摘要。
 * 所属领域：vpk。
 * 边界：只保留 2D 俯视预览与信息展示需要的字段，不携带完整连接目标列表与可见性列表。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 导航区域摘要。
 *
 * <p>坐标已按两位小数取整，减少大网格文件返回给前端的 JSON 体积。
 * attributes 为基础属性位，spawnFlags 为 L4D2 存放于区域扩展字段里的特殊属性位。
 */
@Getter
@AllArgsConstructor
public final class VpkNavArea {

    /** 区域 ID */
    private final long id;

    /** 矩形最小 X / 最小 Y / 最大 X / 最大 Y */
    private final double minX;
    private final double minY;
    private final double maxX;
    private final double maxY;

    /** 四个角高度的平均值，用于按高度着色 */
    private final double z;

    /** 基础属性位（L4D2 nav_area attribute flags） */
    private final long attributes;

    /** 扩展字段中的特殊属性位（BATTLEFIELD / FINALE / CHECKPOINT 等） */
    private final long spawnFlags;

    /** 四个方向上的连接目标总数 */
    private final int connectionCount;

    /** 四个方向是否有连接的位掩码：bit0 北、bit1 东、bit2 南、bit3 西 */
    private final int connectionMask;

    /** 隐藏点数量 */
    private final int hidingSpotCount;

    /** 所属调用点（Place）ID */
    private final int placeId;
}