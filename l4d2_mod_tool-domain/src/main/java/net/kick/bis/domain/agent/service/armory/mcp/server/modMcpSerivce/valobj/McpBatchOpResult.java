package net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：批量启停的单项结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 批量启停单项结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpBatchOpResult {

    /** 文件名 */
    private String fileName;

    /** 状态：success / failed */
    private String status;

    /** 状态中文描述：成功 / 失败 */
    private String statusDesc;

    /** 结果说明；失败时为原因 */
    private String message;
}