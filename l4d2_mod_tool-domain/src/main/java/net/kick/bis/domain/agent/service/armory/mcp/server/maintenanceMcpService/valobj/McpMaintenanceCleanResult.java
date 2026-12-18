package net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：数据清理执行结果的 MCP 视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据清理执行结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpMaintenanceCleanResult {

    /** 实际删除的条目数 */
    private long removedCount;

    /** 实际释放的字节数（数据库整理后可能小于扫描值） */
    private long freedBytes;

    /** 被清理的类别 key */
    @Builder.Default
    private List<String> cleanedCategories = new ArrayList<>();

    /** 失败项说明；全部成功时为空 */
    @Builder.Default
    private List<String> failures = new ArrayList<>();
}