package net.kick.bis.domain.agent.service.armory.mcp.server.modDetailMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：地图 Mod 章节摘要视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 地图章节。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpMissionChapter {

    /** 章节代码，如 c1m1_hotel */
    private String code;

    /** 章节显示名；缺失时回退为章节代码 */
    private String title;

    /** 支持的游戏模式，如 coop / versus / survival */
    @Builder.Default
    private List<String> modes = new ArrayList<>();
}