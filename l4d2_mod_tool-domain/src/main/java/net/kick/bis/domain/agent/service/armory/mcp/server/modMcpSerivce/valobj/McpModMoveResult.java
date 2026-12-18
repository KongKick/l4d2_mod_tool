package net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：移动 Mod 到指定目录的结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 移动 Mod 结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModMoveResult {

    /** 成功移动的 VPK 数 */
    private int successCount;

    /** 失败数 */
    private int failCount;

    /** 失败说明；无失败时为空列表 */
    @Builder.Default
    private List<String> errors = new ArrayList<>();
}