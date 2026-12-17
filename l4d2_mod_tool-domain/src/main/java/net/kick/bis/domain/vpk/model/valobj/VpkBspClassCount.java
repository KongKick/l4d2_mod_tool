package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：BSP 实体类型统计（classname → 数量）。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class VpkBspClassCount {

    private final String className;
    private final int count;
}