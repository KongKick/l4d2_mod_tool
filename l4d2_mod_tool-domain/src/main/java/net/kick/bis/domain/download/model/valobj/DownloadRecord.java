package net.kick.bis.domain.download.model.valobj;

/*
 * 文件职责：下载任务的持久化记录（值对象），比对外快照多保留恢复下载所需的内部字段。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：DownloadTaskStatusEnum、DownloadSourceEnum。
 * 数据来源/去向：由 DownloadService 写入 download_task 表，进程重启后据此还原任务列表。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.DownloadSourceEnum;
import net.kick.bis.types.enums.DownloadTaskStatusEnum;

/**
 * 下载任务持久化记录。
 *
 * <p>额外保留 fileUrl / saveDir / expectedSize / cleanupPattern，保证重启后仍能展示历史任务，
 * 并为后续「断点续传 / 重新下载」保留必要信息。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadRecord {

    /** 任务 ID（服务端生成） */
    private String id;

    /** 来源类型 */
    private DownloadSourceEnum source;

    /** 来源内标识 */
    private String sourceId;

    /** 展示标题 */
    private String title;

    /** 下载直链 */
    private String fileUrl;

    /** 落盘文件名 */
    private String filename;

    /** 目标目录绝对路径 */
    private String saveDir;

    /** 完成后的绝对路径 */
    private String filePath;

    /** 下载完成时文件的最后修改时间，epoch 毫秒；0 表示未知，用于改名后的指纹匹配 */
    private Long fileLastModified;

    /** 来源声明大小，未知为 0 */
    private Long expectedSize;

    /** 成功后需要清理的同目录通配符 */
    private String cleanupPattern;

    /** 任务状态 */
    private DownloadTaskStatusEnum status;

    /** 进度 0-100 */
    private Integer progress;

    /** 文件总字节数 */
    private Long totalBytes;

    /** 已下载字节数 */
    private Long downloadedBytes;

    /** 实时速度，字节/秒 */
    private Long speedBytesPerSec;

    /** 失败原因 */
    private String error;

    /** 创建时间，epoch 毫秒，用于排序 */
    private Long createdAtMillis;

    /** 最后更新时间，epoch 毫秒，用于排序；由库中 update_time 回填 */
    private Long updatedAtMillis;

    /** 创建时间，展示用字符串 */
    private String createdAt;
}
