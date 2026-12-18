package net.kick.bis.domain.agent.service.armory.mcp.server.modImportMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：一次导入操作的结果汇总。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Mod 导入结果汇总。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModImportSummary {

    /** 源文件总数 */
    private int total;

    /** 成功导入数 */
    private int imported;

    /** 同名跳过数 */
    private int skipped;

    /** 失败数 */
    private int failed;

    /** 逐项结果 */
    @Builder.Default
    private List<McpModImportItem> items = new ArrayList<>();
}