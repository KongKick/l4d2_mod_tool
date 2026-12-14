package net.kick.bis.domain.conflict.service;

/*
 * 文件职责：冲突文件的文本预览读取契约。
 * 所属层：领域层（domain.conflict），由 ConflictController 调用。
 */

import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 冲突文件文本预览服务。
 *
 * <p>只允许读取 addons 根目录与 workshop 子目录下的 VPK，并按 VPK 内部相对路径定位条目；
 * 其他位置一律拒绝，避免通过接口读取任意磁盘文件。
 */
public interface IConflictTextService {

    /**
     * 读取指定 VPK 中某个文本条目的内容。
     *
     * @param addonDir addons 根目录
     * @param vpkPath  VPK 绝对路径；必须位于 addons 根目录或 addons/workshop
     * @param filePath VPK 内部相对路径（冲突检测返回的路径，大小写不敏感）
     * @return 解码后的文本、编码、字节数与行数
     * @throws IOException             打开/读取 VPK 失败
     * @throws IllegalArgumentException 路径越界、VPK 不存在、条目缺失、文件过大或不是文本
     * 副作用：只读打开 VPK，不修改任何文件
     */
    ConflictTextPreview read(Path addonDir, String vpkPath, String filePath) throws IOException;
}
