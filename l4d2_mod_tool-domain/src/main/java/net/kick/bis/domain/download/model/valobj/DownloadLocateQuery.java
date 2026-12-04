package net.kick.bis.domain.download.model.valobj;

/*
 * 文件职责：删除下载文件时的定位查询参数（值对象）。
 * 所属领域：download。
 * 关键依赖：无。
 * 数据来源/去向：由 DownloadService 从 DownloadRecord 组装，交给 IDownloadFileLocator 责任链逐级查找真实文件。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 定位查询：描述「要删的是哪个任务的哪个文件」。
 *
 * <p>库里记录的路径可能已过期（文件被移动或改名），因此这里同时给出
 * 路径、文件名、内容指纹与来源标识，供责任链逐级尝试。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadLocateQuery {

    /** 任务 ID，仅用于日志与结果回填 */
    private String taskId;

    /** 下载时的目标目录（addons 根目录），所有候选必须位于其下 */
    private String saveDir;

    /** 落盘文件名（含扩展名） */
    private String filename;

    /** 下载完成时记录的绝对路径；可能已过期 */
    private String filePath;

    /** 文件大小，单位字节；用于内容指纹匹配 */
    private long sizeBytes;

    /** 下载完成时的最后修改时间，epoch 毫秒；0 表示未知 */
    private long lastModified;

    /** 来源内标识（工坊物品 ID 等），用于来源通配兜底 */
    private String sourceId;
}
