package net.kick.bis.domain.mod.model.valobj;

/*
 * 文件职责：导出 ZIP 的结果值对象，记录输出路径与写入统计。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：无。
 * 被谁调用：ModExportService 返回给 trigger 层 Converter。
 * 结构说明：不可变值对象。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 导出 ZIP 结果。
 *
 * <p>生命周期：每次导出新建，只用于返回，不进入实体。
 * <p>线程安全：不可变，可安全共享。
 */
@Getter
@AllArgsConstructor
public final class ModExportResult {

    /** 生成的 ZIP 绝对路径 */
    private final String outputPath;

    /** 请求导出的文件数 */
    private final int totalFiles;

    /** 实际写入成功的 VPK 数 */
    private final int exportedFiles;
}
