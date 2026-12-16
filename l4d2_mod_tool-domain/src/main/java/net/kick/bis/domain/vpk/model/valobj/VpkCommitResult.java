package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：编辑会话提交、重建 VPK 后的结果。
 * 所属领域：vpk。
 * 数据来源：VpkRewriter 重建并原子替换原 VPK 后返回。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * VPK 保存结果。
 *
 * <p>线程安全：不可变值对象。
 */
@Getter
@AllArgsConstructor
public final class VpkCommitResult {

    /** 被更新的 VPK 文件名 */
    private final String fileName;

    /** 重建后目录树中的文件总数 */
    private final int fileCount;

    /** 本次应用回 VPK 的脏文件数 */
    private final int dirtyCount;

    /** 重建后的 VPK 文件大小，单位字节 */
    private final long sizeBytes;

    /** 替换前备份路径；没有生成备份时为 null */
    private final String backupPath;
}