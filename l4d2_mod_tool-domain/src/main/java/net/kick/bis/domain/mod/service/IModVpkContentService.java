package net.kick.bis.domain.mod.service;

/*
 * 文件职责：Mod VPK 浏览/编辑的领域服务契约；入参只接受 Mod 文件名。
 * 所属领域：mod。
 * 边界：具体 VPK 解析与重建由 vpk 领域实现。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkFileData;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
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

    VpkEditSessionInfo beginEdit(String addonDir, String fileName) throws IOException;

    VpkTextFile readEditText(String sessionId, String entryPath) throws IOException;

    VpkFileData readEditFile(String sessionId, String entryPath, int maxBytes) throws IOException;

    /** 读取编辑会话中的 .vtf 并解码为 PNG 预览（优先返回工作区版本） */
    VpkVtfPreview readEditVtf(String sessionId, String entryPath) throws IOException;

    /** 读取编辑会话中的 .pcf 并返回只读结构预览（优先返回工作区版本） */
    VpkPcfPreview readEditPcf(String sessionId, String entryPath) throws IOException;

    VpkEditFileInfo writeEditText(String sessionId, String entryPath,
                                  String content, String encoding, String newline) throws IOException;

    VpkEditFileInfo replaceEditFile(String sessionId, String entryPath,
                                    InputStream input, long size) throws IOException;

    /** 把 .nuc 条目解密后另存为 .nut 文件，返回写入的绝对路径 */
    String exportNut(String addonDir, String fileName, String sessionId,
                     String entryPath, String targetPath) throws IOException;

    VpkCommitResult commit(String sessionId) throws IOException;

    void cancel(String sessionId);
}