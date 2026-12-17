package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：BSP 引用的材质/贴图条目（名称与尺寸）。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class VpkBspTexture {

    private final String name;
    private final int width;
    private final int height;
}