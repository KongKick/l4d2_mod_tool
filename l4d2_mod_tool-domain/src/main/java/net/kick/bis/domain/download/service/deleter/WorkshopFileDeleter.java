package net.kick.bis.domain.download.service.deleter;

/*
 * 文件职责：工坊来源的删除器：把文件移入回收站，可在回收站恢复。
 * 所属领域：download。
 * 关键依赖：IRecycleBinService（回收站领域服务）。
 * 数据来源/去向：文件 → 数据目录 recycle/，同时清理标签、元数据缓存与 addonlist 条目。
 */

import net.kick.bis.domain.download.model.valobj.DownloadDeleteContext;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import net.kick.bis.domain.recycle.service.IRecycleBinService;
import net.kick.bis.types.enums.DownloadSourceEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 工坊下载删除器：移入回收站而不是直接删除。
 *
 * <p>工坊 Mod 是用户花时间下载的资产，误删代价大；复用回收站也能一并处理
 * 同名伴随文件、标签与加载顺序等关联状态。
 */
@Component
public class WorkshopFileDeleter extends AbstractFileDeleter {

    @Autowired
    private IRecycleBinService recycleBinService;

    @Override
    public DownloadSourceEnum source() {
        return DownloadSourceEnum.WORKSHOP;
    }

    @Override
    protected String doDelete(DownloadDeleteContext context, FileLocateCandidate candidate) throws Exception {
        recycleBinService.trashMod(context.getSaveDir(), candidate.getFileName(), candidate.getPath());
        return "已将文件移入回收站，可在回收站恢复";
    }
}
