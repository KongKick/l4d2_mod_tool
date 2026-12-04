package net.kick.bis.domain.download.service.locator;

/*
 * 文件职责：定位链第 1 环——按库中记录的绝对路径精确查找。
 * 所属领域：download。
 * 关键依赖：DownloadLocateQuery#filePath。
 * 数据来源/去向：文件仍在原位置时立即命中，是最常见且最可信的情况。
 */

import net.kick.bis.domain.download.model.valobj.DownloadLocateQuery;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 记录路径节点：完全按 download_task.file_path 定位。
 *
 * <p>命中即为高可信候选，链路不再往下走。
 */
@Component
public class RecordedPathNode extends AbstractLocateNode {

    @Override
    protected List<FileLocateCandidate> doLocate(DownloadLocateQuery query, LocateContext context) {
        if (StringUtils.isBlank(query.getFilePath())) {
            return List.of();
        }
        Path path;
        try {
            path = Paths.get(query.getFilePath());
        } catch (Exception e) {
            return List.of();
        }
        return single(toCandidate(context, path, FileLocateCandidate.MatchReason.RECORDED_PATH, true));
    }
}
