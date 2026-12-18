package net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：数据清理扫描结果的 MCP 视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据清理扫描汇总。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpMaintenanceScanResult {

    /** 各个可清理类别 */
    @Builder.Default
    private List<McpMaintenanceCategory> categories = new ArrayList<>();

    /** 合计可释放字节数（不含不占磁盘的数据库记录） */
    private long totalBytes;

    /** 合计条目数 */
    private long totalCount;
}