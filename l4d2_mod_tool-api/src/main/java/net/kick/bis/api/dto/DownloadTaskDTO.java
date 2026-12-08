package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：下载任务状态快照，作为 GET /api/v1/downloads 的列表元素与 SSE /api/v1/downloads/stream 的事件载荷。
 * 使用方：trigger 层 DownloadController；字段由 domain.download 的 DownloadTask 映射而来。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 下载任务状态
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadTaskDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 任务 ID（服务端生成），与 /cancel 请求中的 taskId 对应 */
    private String id;
    /** 来源类型：workshop / direct / other */
    private String source;
    /** 来源内标识（工坊物品 ID 等） */
    private String sourceId;
    /** 展示标题 */
    private String title;
    /** 落盘文件名（含扩展名） */
    private String filename;
    /** 下载完成后的绝对路径；未完成或文件已删除时为 null */
    private String filePath;
    /** 文件是否已被删除（含移入回收站）；true 时列表显示「文件已删除」而不是删除按钮 */
    private boolean fileDeleted;
    /** pending / downloading / completed / failed / cancelled */
    private String status;
    /** 0-100，总大小未知时为 0 */
    private int progress;
    /** 文件总字节数，未知时为 0 */
    private long totalBytes;
    /** 已下载字节数 */
    private long downloadedBytes;
    /** 实时下载速度，单位：字节/秒；未在下载中时为 0 */
    private long speedBytesPerSec;
    /** 失败原因（中文），status=failed 时非空，其余为 null */
    private String error;
    /** 任务创建时间（展示用字符串），由服务端生成 */
    private String createdAt;
    /** 任务创建时间，epoch 毫秒，供排序展示 */
    private Long createdAtMillis;
    /** 任务最后更新时间，epoch 毫秒；未知时为 null */
    private Long updatedAtMillis;
}
