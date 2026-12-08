package net.kick.bis.domain.download.model.valobj;

/*
 * 文件职责：下载任务对外快照（值对象），是接口与 SSE 的事件载荷。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：DownloadTaskStatusEnum、DownloadSourceEnum。
 * 数据来源/去向：由 DownloadService 从内存任务或库中记录转换，交给 trigger 层 Converter 与 SSE 广播。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.DownloadSourceEnum;
import net.kick.bis.types.enums.DownloadTaskStatusEnum;

/**
 * 下载任务状态快照。
 *
 * <p>字段与前端契约一一对应；不暴露 fileUrl 等内部字段。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadTask {

    /** 任务 ID（服务端生成），与取消请求中的 taskId 对应 */
    private String id;

    /** 来源类型 */
    private DownloadSourceEnum source;

    /** 来源内标识（工坊物品 ID 等） */
    private String sourceId;

    /** 展示标题 */
    private String title;

    /** 落盘文件名（含扩展名） */
    private String filename;

    /** 下载完成后的绝对路径；未完成或文件已删除时为 null */
    private String filePath;

    /** 文件是否已被删除（含移入回收站）；true 时列表显示「文件已删除」 */
    private boolean fileDeleted;

    /** 任务状态 */
    private DownloadTaskStatusEnum status;

    /** 进度 0-100，总大小未知时为 0 */
    private int progress;

    /** 文件总字节数，未知时为 0 */
    private long totalBytes;

    /** 已下载字节数 */
    private long downloadedBytes;

    /** 实时下载速度，单位：字节/秒；未在下载中时为 0 */
    private long speedBytesPerSec;

    /** 失败原因（中文，已做友好化转换）；非失败状态为 null */
    private String error;

    /** 任务创建时间（展示用字符串），由服务端生成 */
    private String createdAt;

    /** 任务创建时间，epoch 毫秒，用于排序 */
    private Long createdAtMillis;

    /** 任务最后更新时间，epoch 毫秒，用于排序；未知时为 null */
    private Long updatedAtMillis;
}
