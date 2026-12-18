package net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：安装包下载进度快照视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 安装包下载进度。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpUpdateProgress {

    /** 阶段：idle / downloading / done / failed */
    private String stage;
    /** 阶段中文描述 */
    private String message;
    /** 进度百分比 0-100 */
    private int percent;
    /** 已下载字节数 */
    private long downloadedBytes;
    /** 总字节数；未知时为 0 */
    private long totalBytes;
    /** 实时下载速度（字节/秒） */
    private long speedBytesPerSec;
    /** 安装包文件名 */
    private String fileName;
    /** 对应版本号 */
    private String version;
    /** 下载完成后的安装包绝对路径；未完成时为 null */
    private String filePath;
    /** 失败或取消原因 */
    private String error;
}