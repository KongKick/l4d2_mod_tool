package net.kick.bis.domain.mod.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.vpk.model.valobj.VpkDetail;

/**
 * Mod 详情：实体状态 + 仅详情需要读取的 VPK 补充信息。
 *
 * <p>数据来源：ModDetailService 定位文件后，用 VpkParser（标签/addoninfo）与
 * VpkDetailReader（预览图/地图章节）组合而成。
 * <p>职责边界：只作为领域服务返回值，不承载行为；由 trigger 层 Converter 映射为响应 DTO。
 */
@Getter
@AllArgsConstructor
public final class ModDetail {

    /** Mod 实体：身份、位置、启停状态与解析元数据 */
    private final ModEntity mod;

    /** 预览图与地图信息；读取失败时为 VpkDetail.EMPTY */
    private final VpkDetail vpk;
}
