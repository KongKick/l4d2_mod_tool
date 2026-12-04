package net.kick.bis.domain.download.model.valobj;

/*
 * 文件职责：删除请求上下文（值对象），交给具体来源的删除器执行。
 * 所属领域：download。
 * 关键依赖：DownloadLocateQuery / FileLocateCandidate。
 * 数据来源/去向：由 DownloadService 组装，传入 IDownloadedFileDeleter#delete。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.DownloadSourceEnum;

/**
 * 删除上下文。
 *
 * <p>只携带执行删除所需的最小信息；不包含任务状态等业务字段，避免删除器反向依赖服务层。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadDeleteContext {

    /** 任务 ID */
    private String taskId;

    /** 来源类型，决定由哪个删除器处理 */
    private DownloadSourceEnum source;

    /** 来源内标识（工坊物品 ID 等） */
    private String sourceId;

    /** addons 根目录：删除器需要的基准目录（工坊移入回收站需要它） */
    private String saveDir;

    /** 已确认要删除的候选文件 */
    private FileLocateCandidate candidate;

    /** 任务标题，仅用于回收站条目的展示名 */
    private String title;
}
