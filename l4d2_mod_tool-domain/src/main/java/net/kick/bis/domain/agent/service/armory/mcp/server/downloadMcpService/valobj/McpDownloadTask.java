package net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— 单个下载任务摘要。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 下载任务摘要（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpDownloadTask {

    /** 任务 ID，查询详情 / 取消 / 重试 / 删除时作为 taskId 传入 */
    private String id;

    /** 来源：workshop（创意工坊）/ direct（直链）/ other */
    private String source;

    /** 来源标识：工坊 ID 或直链来源标识 */
    private String sourceId;

    /** 任务标题 */
    private String title;

    /** 保存的文件名 */
    private String filename;

    /** 下载完成后的文件绝对路径；未完成或文件已被删除时为 null */
    private String filePath;

    /** 下载完成的文件是否已被删除 */
    private boolean fileDeleted;

    /** 状态：pending / downloading / completed / failed / cancelled */
    private String status;

    /** 进度百分比 0~100 */
    private int progress;

    /** 文件总字节数；未知时为 0 */
    private long totalBytes;

    /** 已下载字节数 */
    private long downloadedBytes;

    /** 当前下载速度（字节/秒） */
    private long speedBytesPerSec;

    /** 失败原因；非失败状态为 null */
    private String error;

    /** 创建时间，格式 yyyy-MM-dd HH:mm:ss */
    private String createdAt;

    /** 最近更新时间，格式 yyyy-MM-dd HH:mm；缺失为 null */
    private String updatedAt;
}