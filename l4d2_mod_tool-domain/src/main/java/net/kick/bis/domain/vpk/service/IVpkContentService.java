package net.kick.bis.domain.vpk.service;

/*
 * 文件职责：VPK「浏览内容」与写时复制编辑会话的领域服务契约。
 * 所属领域：vpk。
 * 边界：服务只接收已定位的 .vpk 路径；Mod 文件名到真实路径的解析由 mod 领域负责。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkBspPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkFileData;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkNavPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPhyInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;
import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

public interface IVpkContentService {

    /** 读取目录树摘要；不读取条目正文 */
    VpkContent content(Path vpkPath) throws IOException;

    /** 读取条目开头一段原始字节，用于图片/二进制预览 */
    VpkFileData file(Path vpkPath, String entryPath, int maxBytes) throws IOException;

    /** 读取文本条目并按原编码解码，用于只读预览 */
    VpkTextFile text(Path vpkPath, String entryPath, int maxBytes) throws IOException;

    /** 解析 .vtf 贴图并解码为 PNG 预览 */
    VpkVtfPreview vtf(Path vpkPath, String entryPath) throws IOException;

    /** 解析 .pcf 粒子文件并返回只读结构预览 */
    VpkPcfPreview pcf(Path vpkPath, String entryPath) throws IOException;

    /** 解析 .bsp 地图文件并返回只读结构预览（按范围读取，不整块载入） */
    VpkBspPreview bsp(Path vpkPath, String entryPath) throws IOException;

    /** 解析 .nav 导航网格文件并返回只读预览（L4D2 v16 / subVersion 14） */
    VpkNavPreview nav(Path vpkPath, String entryPath) throws IOException;

    /** 解析 Source 模型（.mdl / .vvd / .vtx）并返回只读预览元信息（最高细节 LOD0） */
    VpkModelPreview model(Path vpkPath, String entryPath) throws IOException;

    /** 把模型的 LOD0 网格编码为二进制数据；布局见 VpkModelMeshCodec，模型不可解析时抛出 IllegalArgumentException */
    byte[] modelMesh(Path vpkPath, String entryPath) throws IOException;

    /** 读取模型材质使用的基础贴图（entryPath 为 .vtf 的 VPK 内部路径）并解码为 PNG 预览 */
    VpkVtfPreview modelTexture(Path vpkPath, String entryPath) throws IOException;

    /** 解析 .phy 物理碰撞文件并返回只读信息 */
    VpkPhyInfo phy(Path vpkPath, String entryPath) throws IOException;

    /** 创建写时复制编辑会话；仅 v1 单卷 VPK 可用 */
    VpkEditSessionInfo beginEdit(Path vpkPath) throws IOException;

    /** 读取编辑会话中的文本（优先返回工作区版本） */
    VpkTextFile readEditText(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的原始字节（优先返回工作区版本），用于替换后的图片/二进制预览 */
    VpkFileData readEditFile(String sessionId, String entryPath, int maxBytes) throws IOException;

    /** 读取编辑会话中的 .vtf 贴图并解码为 PNG 预览（优先返回工作区版本） */
    VpkVtfPreview readEditVtf(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的 .pcf 粒子文件并返回只读结构预览（优先返回工作区版本） */
    VpkPcfPreview readEditPcf(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的 .bsp 地图并返回只读结构预览（优先返回工作区版本） */
    VpkBspPreview readEditBsp(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的 .nav 导航网格并返回只读预览（优先返回工作区版本） */
    VpkNavPreview readEditNav(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的 Source 模型并返回只读预览元信息（优先返回工作区版本） */
    VpkModelPreview readEditModel(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中模型的 LOD0 网格二进制数据（优先返回工作区版本） */
    byte[] readEditModelMesh(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中模型材质使用的基础贴图并解码为 PNG 预览（优先返回工作区版本） */
    VpkVtfPreview readEditModelTexture(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的 .phy 物理碰撞文件并返回只读信息（优先返回工作区版本） */
    VpkPhyInfo readEditPhy(String sessionId, String entryPath) throws IOException;

    /**
     * 把编辑后的文本写回会话工作区，不立即改原 VPK。
     *
     * @param content  编辑器内容
     * @param encoding 原编码标识
     * @param newline  原换行方式 crlf / lf
     */
    VpkEditFileInfo writeEditText(String sessionId, String entryPath,
                                  String content, String encoding, String newline) throws IOException;

    /**
     * 把 .nuc 条目解密后另存为 .nut 文件；只读 VPK/工作区，不修改原归档。
     *
     * @param sessionId  编辑会话 ID，可为 null；有会话且条目已在工作区修改时导出工作区版本
     * @param targetPath 导出目标，必须以 .nut 结尾且目录已存在
     * @return 写入的文件绝对路径
     */
    String exportNut(Path vpkPath, String sessionId, String entryPath, String targetPath) throws IOException;

    /**
     * 把模型的 LOD0 网格另存为 OBJ 文件；只读 VPK/工作区，不修改原归档。
     *
     * @param sessionId  编辑会话 ID，可为 null；有会话且相关文件已在工作区修改时导出工作区版本
     * @param targetPath 导出目标，必须以 .obj 结尾且目录已存在
     * @return 写入的文件绝对路径
     */
    String exportObj(Path vpkPath, String sessionId, String entryPath, String targetPath) throws IOException;

    /**
     * 用上传流替换会话中的任意条目；只写入工作区，提交时才重建 VPK。
     *
     * @param input    上传内容
     * @param size     声明大小，仅用于提前拒绝超大文件；小于 0 表示未知
     */
    VpkEditFileInfo replaceEditFile(String sessionId, String entryPath,
                                    InputStream input, long size) throws IOException;

    /** 把工作区脏文件流式重建回原 VPK，并原子替换 */
    VpkCommitResult commit(String sessionId) throws IOException;

    /** 放弃会话并删除工作区临时目录 */
    void cancel(String sessionId);

    /** 查询编辑会话对应的源 VPK 路径（会话不存在时返回 null），供写前文件备份定位目标 */
    java.nio.file.Path getEditSessionSourcePath(String sessionId);
}