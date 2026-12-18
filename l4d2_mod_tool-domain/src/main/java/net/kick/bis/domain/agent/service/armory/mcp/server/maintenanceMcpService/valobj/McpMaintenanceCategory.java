package net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个可清理类别的精简视图，供模型向用户说明「有什么、占多少、清掉会怎样」。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 一类可清理数据的扫描结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpMaintenanceCategory {

    /** 类别键：db_logical_deleted / download_temp / snapshot_temp / recycle_bin */
    private String key;

    /** 展示名称 */
    private String label;

    /** 说明：这类数据是什么、清掉后有什么影响 */
    private String description;

    /** 条目数（记录行数或目录/文件个数） */
    private long count;

    /** 占用字节数；数据库记录类不占磁盘时为 0 */
    private long bytes;

    /** 是否可清理 */
    private boolean cleanable;

    /** 示例条目名称，最多几条 */
    @Builder.Default
    private List<String> samples = new ArrayList<>();
}