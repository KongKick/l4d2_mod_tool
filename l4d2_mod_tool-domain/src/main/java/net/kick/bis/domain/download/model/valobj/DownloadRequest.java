package net.kick.bis.domain.download.model.valobj;

/*
 * 文件职责：通用下载请求（值对象），描述「下载什么、存到哪、叫什么名」。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：DownloadSourceEnum。
 * 数据来源/去向：由调用方（如工坊下载）组装，交给 IDownloadService#start 创建后台任务。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.DownloadSourceEnum;

/**
 * 一次下载请求。
 *
 * <p>本模块只负责「把 fileUrl 下到 saveDir 下的 fileName」，不关心资源类型，
 * 因此除创意工坊外，直链、其它资源站都可以复用同一套任务、进度与取消逻辑。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadRequest {

    /** 来源类型：决定 sourceId 的语义与前端展示 */
    private DownloadSourceEnum source;

    /** 来源内标识：工坊物品 ID、直链来源的资源 ID 等，仅用于展示与去重 */
    private String sourceId;

    /** 展示标题，空则回退为 sourceId 或下载地址 */
    private String title;

    /** 下载直链（http/https），必填 */
    private String fileUrl;

    /** 落盘文件名（含扩展名），空则按 sourceId 生成 */
    private String fileName;

    /** 目标目录绝对路径（调用方保证存在或可创建） */
    private String saveDir;

    /** 来源声明的大小，单位字节；未知填 0 */
    private long expectedSize;

    /**
     * 下载成功后需要清理的同目录文件名通配符（如 {@code 3849405119.*}）。
     *
     * <p>用于「同一资源只保留一份」的场景，空表示不清理。
     */
    private String cleanupPattern;
}
