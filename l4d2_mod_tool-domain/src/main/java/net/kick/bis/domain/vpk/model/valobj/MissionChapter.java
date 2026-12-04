package net.kick.bis.domain.vpk.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 地图 VPK 的单个章节。
 *
 * <p>数据来源：VPK 内置 missions/*.txt 的 mission 块中每个带 Map 字段的子块。
 * <p>职责边界：只承载展示所需的章节代码、显示名与模式列表，不参与标签识别。
 */
@Getter
@AllArgsConstructor
public final class MissionChapter {

    /** 章节代码，如 c1m1_hotel */
    private final String code;

    /** 章节显示名，如 The Hotel；缺失时回退为章节代码 */
    private final String title;

    /** 支持的游戏模式原始值，如 coop / versus / survival */
    private final List<String> modes;
}
