package net.kick.bis.domain.conflict.service;

import net.kick.bis.domain.conflict.model.valobj.ConflictResult;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Mod 冲突检测领域服务。
 *
 * <p>扫描 addons 根目录与 workshop 下的 VPK，按「内部文件路径重复」聚合冲突组并分级。
 */
public interface IConflictService {

    /**
     * 扫描 addons 根目录与 workshop 下的全部 VPK，按重复内部路径聚合冲突组，并按严重程度排序返回。
     *
     * @param addonDir addons 根目录
     * @return 冲突组、扫描的 VPK 数量与总冲突数；目录不存在时返回空结果
     * @throws IOException 列出目录失败
     * 副作用：只读（解析 VPK 目录树）；内部使用 parallelStream 并行解析
     */
    ConflictResult check(Path addonDir) throws IOException;
}
