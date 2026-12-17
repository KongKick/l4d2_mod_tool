package net.kick.bis.domain.conflict.service;

/*
 * 文件职责：冲突文件的文本预览读取契约。
 * 所属层：领域层（domain.conflict），由 ConflictController 调用。
 */

import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 冲突文件文本预览与保存服务。
 *
 * <p>只允许操作 addons 根目录与 workshop 子目录下的 VPK，并按 VPK 内部相对路径定位条目；
 * 其他位置一律拒绝，避免通过接口读写任意磁盘文件。
 */
public interface IConflictTextService {

    /**
     * 读取指定 VPK 中某个文本条目的内容。
     *
     * @param addonDir addons 根目录
     * @param vpkPath  VPK 绝对路径；必须位于 addons 根目录或 addons/workshop
     * @param filePath VPK 内部相对路径（冲突检测返回的路径，大小写不敏感）
     * @return 解码后的文本、编码、换行、字节数与行数
     * @throws IOException             打开/读取 VPK 失败
     * @throws IllegalArgumentException 路径越界、VPK 不存在、条目缺失、文件过大或不是文本
     * 副作用：只读打开 VPK，不修改任何文件
     */
    ConflictTextPreview read(Path addonDir, String vpkPath, String filePath) throws IOException;

    /**
     * 把编辑后的文本写回指定 VPK 中的已有条目。
     *
     * <p>内部创建一次写时复制编辑会话，写入工作区后立即提交重建 VPK；
     * 提交前会把原 VPK 备份为 .bak，失败时原 VPK 保持不变并清理临时会话。
     *
     * @param addonDir addons 根目录
     * @param vpkPath  VPK 绝对路径；必须位于 addons 根目录或 addons/workshop
     * @param filePath VPK 内部相对路径（取预览返回的实际条目路径）
     * @param content  编辑器中的完整文本
     * @param encoding 编码标识：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030
     * @param newline  换行方式：crlf / lf
     * @return 重建结果（文件名、文件数、脏文件数、新体积、备份路径）
     * @throws IOException              VPK 读写或重建失败
     * @throws IllegalArgumentException 路径越界、VPK 不可编辑、条目不存在或不是文本
     * 副作用：覆盖写入指定 VPK，并在同目录生成 .bak 备份
     */
    VpkCommitResult save(Path addonDir, String vpkPath, String filePath,
                         String content, String encoding, String newline) throws IOException;
}
