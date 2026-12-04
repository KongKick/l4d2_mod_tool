package net.kick.bis.domain.download.service.locator;

/*
 * 文件职责：定位链第 4 环——按来源标识通配（工坊 ID .*）查找。
 * 所属领域：download。
 * 关键依赖：DownloadLocateQuery#sourceId。
 * 数据来源/去向：工坊下载的落盘名是 `<工坊ID>.vpk`，扩展名被改时靠前缀仍可找回。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.download.model.valobj.DownloadLocateQuery;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 来源通配节点：以 sourceId（工坊物品 ID）为前缀做通配匹配。
 *
 * <p>只接受纯数字来源标识，避免把 `unknown` 或直链文件名当成前缀误伤其他文件。
 */
@Slf4j
@Component
public class SourcePatternNode extends AbstractLocateNode {

    @Override
    protected List<FileLocateCandidate> doLocate(DownloadLocateQuery query, LocateContext context) {
        String sourceId = query.getSourceId();
        // 只对纯数字的工坊 ID 做前缀匹配，其它来源不适用
        if (StringUtils.isBlank(sourceId) || !sourceId.matches("\\d{3,20}")) {
            return List.of();
        }
        List<FileLocateCandidate> hits = new ArrayList<>();
        for (Path dir : scanDirs(context)) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            // 前缀匹配：sourceId + 任意扩展名
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, sourceId + ".*")) {
                for (Path file : stream) {
                    FileLocateCandidate candidate =
                            toCandidate(context, file, FileLocateCandidate.MatchReason.SOURCE_PATTERN, false);
                    if (candidate != null) {
                        hits.add(candidate);
                    }
                }
            } catch (IOException e) {
                log.warn("扫描来源文件失败: {}", dir, e);
            }
        }
        if (hits.size() == 1) {
            hits.get(0).setConfident(true);
        }
        return hits;
    }
}
