package net.kick.bis.domain.download.service.deleter;

/*
 * 文件职责：直链 / 其它来源的删除器：直接删除磁盘文件。
 * 所属领域：download。
 * 关键依赖：Files。
 * 数据来源/去向：删除 addons 下的下载产物；不写入回收站，不可恢复。
 */

import net.kick.bis.domain.download.model.valobj.DownloadDeleteContext;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import net.kick.bis.types.enums.DownloadSourceEnum;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * 直链/其它来源删除器：直接删除文件，不进入回收站。
 *
 * <p>这类文件通常是临时产物或可重新获取的资源，保留回收站只会堆积垃圾。
 * 后续接入其它来源时若需要回收站语义，新增一个实现即可，无需改动本类。
 */
@Component
public class DirectFileDeleter extends AbstractFileDeleter {

    @Override
    public DownloadSourceEnum source() {
        // 直链与「其他来源」共用同一套直接删除语义，OTHER 由服务层回退到本实现
        return DownloadSourceEnum.DIRECT;
    }

    @Override
    protected String doDelete(DownloadDeleteContext context, FileLocateCandidate candidate) throws Exception {
        Files.deleteIfExists(Paths.get(candidate.getPath()));
        return "已删除文件，不可恢复";
    }
}
