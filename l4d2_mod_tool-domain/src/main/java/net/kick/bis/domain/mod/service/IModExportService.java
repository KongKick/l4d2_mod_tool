package net.kick.bis.domain.mod.service;

/*
 * 文件职责：把选中的 Mod 打包导出为 ZIP，可选附带预览图/元数据、可选按标题重命名。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：IModMetaRepository（取 Mod 标题用于重命名）。
 * 被谁调用：trigger 模块 ModController#exportZip。
 * 数据来源/去向：只读 addons 下的 VPK 与同名伴随文件，写入用户指定的 ZIP 路径。
 */

import net.kick.bis.domain.mod.model.valobj.ModExportResult;

import java.io.IOException;
import java.util.List;

/**
 * Mod 导出服务端口。
 */
public interface IModExportService {

    /**
     * 把选中的 VPK 打包为 ZIP。
     *
     * @param addonDir       addons 目录绝对路径
     * @param fileNames      待导出的 .vpk 文件名列表（仅 base name）
     * @param outputPath     ZIP 输出绝对路径，父目录必须已存在
     * @param includeExtra   是否附带同名预览图与 .meta 文件
     * @param renameToTitle  是否在 ZIP 内按 Mod 标题重命名条目
     * @return 输出路径与写入统计
     * @throws IllegalArgumentException 目录或输出路径非法、文件列表为空
     * @throws IOException              创建 ZIP 或读取源文件失败
     * 副作用：创建或覆盖 outputPath 指向的 ZIP 文件；不修改、不删除源文件。
     */
    ModExportResult exportZip(String addonDir, List<String> fileNames, String outputPath,
                              boolean includeExtra, boolean renameToTitle) throws IOException;
}
