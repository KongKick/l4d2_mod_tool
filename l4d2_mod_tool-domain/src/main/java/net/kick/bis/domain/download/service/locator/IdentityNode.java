package net.kick.bis.domain.download.service.locator;

/*
 * 文件职责：定位链第 3 环——按内容指纹（大小 + 修改时间）查找，解决「文件被改名」。
 * 所属领域：download。
 * 关键依赖：Files（目录遍历与属性读取）。
 * 数据来源/去向：扫描 addons 三个子目录，比对 download_task 记录的 size 与 lastModified。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.download.model.valobj.DownloadLocateQuery;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 身份指纹节点：文件名被改后，用「大小 + 修改时间」认回同一个文件。
 *
 * <p>为什么用修改时间而不是文件名：重命名不改变文件内容，大小与 mtime 都会保留；
 * 因此即使被改成完全不同的名字也能命中。
 *
 * <p>约束：只扫 addons 根目录、disabled 与 workshop 三个层级，不递归子树，
 * 与 Mod 管理对 Mod 文件位置的定义保持一致。
 */
@Slf4j
@Component
public class IdentityNode extends AbstractLocateNode {

    @Override
    protected List<FileLocateCandidate> doLocate(DownloadLocateQuery query, LocateContext context) {
        // 大小或修改时间未知时无法比对，交给后续节点
        if (query.getSizeBytes() <= 0 || query.getLastModified() <= 0) {
            return List.of();
        }
        List<FileLocateCandidate> hits = new ArrayList<>();
        for (Path dir : scanDirs(context)) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, vpkPattern())) {
                for (Path file : stream) {
                    if (!Files.isRegularFile(file)) {
                        continue;
                    }
                    if (matches(query, file)) {
                        FileLocateCandidate candidate =
                                toCandidate(context, file, FileLocateCandidate.MatchReason.IDENTITY, false);
                        if (candidate != null) {
                            hits.add(candidate);
                        }
                    }
                }
            } catch (IOException e) {
                log.warn("扫描目录失败，跳过身份指纹匹配: {}", dir, e);
            }
        }
        // 指纹唯一命中才可信；多个同大小同时间的文件（如分段包）必须交用户确认
        if (hits.size() == 1) {
            hits.get(0).setConfident(true);
        }
        return hits;
    }

    /** 比对大小与最后修改时间；时间允许 2 秒误差，兼容文件系统的精度差异 */
    private boolean matches(DownloadLocateQuery query, Path file) {
        try {
            long size = Files.size(file);
            if (size != query.getSizeBytes()) {
                return false;
            }
            FileTime modified = Files.getLastModifiedTime(file);
            return Math.abs(modified.toMillis() - query.getLastModified()) <= 2000L;
        } catch (IOException e) {
            return false;
        }
    }
}
