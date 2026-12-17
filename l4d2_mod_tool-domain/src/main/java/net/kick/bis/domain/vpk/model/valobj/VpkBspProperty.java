package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：BSP 实体或 worldspawn 的单条键值属性。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class VpkBspProperty {

    private final String name;
    private final String value;
}