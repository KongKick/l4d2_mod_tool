package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：BSP 非空 lump 概览条目。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class VpkBspLump {

    private final int index;
    private final String name;
    private final int offset;
    private final int length;
    private final int version;
}