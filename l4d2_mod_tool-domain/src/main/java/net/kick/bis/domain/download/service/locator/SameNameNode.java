package net.kick.bis.domain.download.service.locator;

/*
 * 文件职责：定位链第 2 环——按文件名在 addons 各子目录中查找。
 * 所属领域：download。
 * 关键依赖：ModLocationEnum（root / disabled / workshop）。
 * 数据来源/去向：用户手动把文件挪到 disabled 或 workshop 目录后，仍能凭文件名找回。
 */

import net.kick.bis.domain.download.model.valobj.DownloadLocateQuery;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 同名文件节点：在根目录、禁用目录、工坊目录三处按文件名查找。
 *
 * <p>命中多个说明同名文件并存（根目录与工坊可能都有），标记为非高可信，交给用户确认。
 */
@Component
public class SameNameNode extends AbstractLocateNode {

    @Override
    protected List<FileLocateCandidate> doLocate(DownloadLocateQuery query, LocateContext context) {
        if (StringUtils.isBlank(query.getFilename())) {
            return List.of();
        }
        List<FileLocateCandidate> hits = new ArrayList<>();
        for (Path dir : scanDirs(context)) {
            FileLocateCandidate candidate = toCandidate(
                    context, dir.resolve(query.getFilename()), FileLocateCandidate.MatchReason.SAME_NAME, false);
            if (candidate != null) {
                hits.add(candidate);
            }
        }
        // 唯一命中才可视为可信，多个同名文件并存必须让用户选
        if (hits.size() == 1) {
            hits.get(0).setConfident(true);
        }
        return hits;
    }
}
