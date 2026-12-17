package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：Source 模型预览中的材质（MDL 贴图槽位）及其贴图解析结果。
 * 所属领域：vpk。
 * 边界：只描述解析结果，不持有贴图像素。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 模型材质。
 *
 * <p>一个材质对应 MDL 里的一个贴图名。同一 VPK 内通常只能找到少部分材质文件，所以查找范围是
 * 「当前 VPK → 同目录其他 VPK → 游戏本体」；仍然找不到时前端使用灰色默认材质。
 * 从其他 Mod 借用的贴图不一定是作者原本使用的那一张，textureSource 用于把这个情况告诉用户。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：无状态。
 */
@Getter
@AllArgsConstructor
public final class VpkModelMaterial {

    /** 材质下标 */
    private final int index;

    /** MDL 内记录的贴图名 */
    private final String name;

    /** 材质文件（.vmt）的内部路径；找不到时为 null */
    private final String vmtPath;

    /** 基础贴图（.vtf）的内部路径；材质或贴图找不到时为 null */
    private final String texturePath;

    /** 状态：vmt-missing（材质文件缺失）/ vtf-missing（贴图缺失）/ ready（可加载贴图） */
    private final String status;

    /** 基础贴图所在的 VPK 说明（如“当前 VPK”“addons/3850512590.vpk”）；贴图找不到时为 null */
    private final String textureSource;

    /** 材质的颜色乘数 R 分量（$color / $color2），未设置时为 1 */
    private final float tintR;

    /** 材质的颜色乘数 G 分量 */
    private final float tintG;

    /** 材质的颜色乘数 B 分量 */
    private final float tintB;

    /** 是否为半透明材质（$translucent） */
    private final boolean translucent;

    /** 是否使用 alpha 测试（$alphatest，镂空贴图） */
    private final boolean alphaTest;
}
