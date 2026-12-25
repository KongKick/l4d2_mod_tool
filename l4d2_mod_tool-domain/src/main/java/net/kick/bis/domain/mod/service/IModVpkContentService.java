package net.kick.bis.domain.mod.service;

/*
 * 文件职责：Mod VPK 浏览/编辑的领域服务契约；入参只接受 Mod 文件名。
 * 所属领域：mod。
 * 边界：具体 VPK 解析与重建由 vpk 领域实现。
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

public interface IModVpkContentService {

    VpkContent content(String addonDir, String fileName) throws IOException;

    VpkFileData file(String addonDir, String fileName, String entryPath, int maxBytes) throws IOException;

    VpkTextFile text(String addonDir, String fileName, String entryPath, int maxBytes) throws IOException;

    /** 解析 .vtf 贴图并解码为 PNG 预览 */
    VpkVtfPreview vtf(String addonDir, String fileName, String entryPath) throws IOException;

    /** 解析 .pcf 粒子文件并返回只读结构预览 */
    VpkPcfPreview pcf(String addonDir, String fileName, String entryPath) throws IOException;

    /** 解析 .bsp 地图文件并返回只读结构预览 */
    VpkBspPreview bsp(String addonDir, String fileName, String entryPath) throws IOException;

    /** 解析 .nav 导航网格并返回只读预览 */
    VpkNavPreview nav(String addonDir, String fileName, String entryPath) throws IOException;

    /** 解析 Source 模型（.mdl / .vvd / .vtx）并返回只读预览元信息 */
    VpkModelPreview model(String addonDir, String fileName, String entryPath) throws IOException;

    /** 把模型的 LOD0 网格编码为二进制数据 */
    byte[] modelMesh(String addonDir, String fileName, String entryPath) throws IOException;

    /** 读取模型材质使用的基础贴图并解码为 PNG 预览 */
    VpkVtfPreview modelTexture(String addonDir, String fileName, String entryPath) throws IOException;

    /** 解析 .phy 物理碰撞文件并返回只读信息 */
    VpkPhyInfo phy(String addonDir, String fileName, String entryPath) throws IOException;

    VpkEditSessionInfo beginEdit(String addonDir, String fileName) throws IOException;

    VpkTextFile readEditText(String sessionId, String entryPath) throws IOException;

    VpkFileData readEditFile(String sessionId, String entryPath, int maxBytes) throws IOException;

    /** 读取编辑会话中的 .vtf 并解码为 PNG 预览（优先返回工作区版本） */
    VpkVtfPreview readEditVtf(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的 .pcf 并返回只读结构预览（优先返回工作区版本） */
    VpkPcfPreview readEditPcf(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的 .bsp 并返回只读结构预览（优先返回工作区版本） */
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

    VpkEditFileInfo writeEditText(String sessionId, String entryPath,
                                  String content, String encoding, String newline) throws IOException;

    VpkEditFileInfo replaceEditFile(String sessionId, String entryPath,
                                    InputStream input, long size) throws IOException;

    /** 把 .nuc 条目解密后另存为 .nut 文件，返回写入的绝对路径 */
    String exportNut(String addonDir, String fileName, String sessionId,
                     String entryPath, String targetPath) throws IOException;

    /** 把模型的 LOD0 网格另存为 .obj 文件，返回写入的绝对路径 */
    String exportObj(String addonDir, String fileName, String sessionId,
                     String entryPath, String targetPath) throws IOException;

    VpkCommitResult commit(String sessionId) throws IOException;

    void cancel(String sessionId);

    /** 查询编辑会话对应的源 VPK 路径（会话不存在时返回 null），供写前文件备份定位目标 */
    java.nio.file.Path getEditSessionSourcePath(String sessionId);
}