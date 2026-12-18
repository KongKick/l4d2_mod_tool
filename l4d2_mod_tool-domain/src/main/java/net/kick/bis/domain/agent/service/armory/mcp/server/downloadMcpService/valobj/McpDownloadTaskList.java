package net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— listDownloadTasks 工具返回值。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * 下载任务列表（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpDownloadTaskList {

    /** 任务总数 */
    private int total;

    /** tasks 是否被截断（超过 50 条时只返回前 50 条） */
    private boolean truncated;

    /** 下载任务摘要列表 */
    private List<McpDownloadTask> tasks;
}