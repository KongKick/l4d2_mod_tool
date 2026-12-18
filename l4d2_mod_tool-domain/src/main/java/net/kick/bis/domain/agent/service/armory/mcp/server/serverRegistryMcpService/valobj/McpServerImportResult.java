package net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：服务器配置导入统计结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务器配置导入结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpServerImportResult {

    /** 新增条数 */
    private int imported;
    /** 覆盖更新条数（同地址但名称或权重不同） */
    private int updated;
    /** 跳过条数（同地址且内容一致） */
    private int skipped;
    /** 失败条数（地址非法、缺字段等） */
    private int failed;
    /** 失败原因列表（最多返回 100 条） */
    @Builder.Default
    private List<String> messages = new ArrayList<>();
    /** 失败原因是否被截断 */
    private boolean messagesTruncated;
}