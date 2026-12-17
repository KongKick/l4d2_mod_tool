package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：BSP 实体详情（classname、targetname、origin 与键值属性）。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

@Getter
@AllArgsConstructor
public final class VpkBspEntity {

    private final String className;
    private final String targetName;
    private final String origin;
    private final List<VpkBspProperty> properties;
}