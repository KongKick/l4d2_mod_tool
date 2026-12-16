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

import java.io.IOException;
import java.io.InputStream;

public interface IModVpkContentService {

    VpkContent content(String addonDir, String fileName) throws IOException;

    VpkFileData file(String addonDir, String fileName, String entryPath, int maxBytes) throws IOException;

    VpkTextFile text(String addonDir, String fileName, String entryPath, int maxBytes) throws IOException;

    VpkEditSessionInfo beginEdit(String addonDir, String fileName) throws IOException;

    VpkTextFile readEditText(String sessionId, String entryPath) throws IOException;

    VpkFileData readEditFile(String sessionId, String entryPath, int maxBytes) throws IOException;

    VpkEditFileInfo writeEditText(String sessionId, String entryPath,
                                  String content, String encoding, String newline) throws IOException;

    VpkEditFileInfo replaceEditFile(String sessionId, String entryPath,
                                    InputStream input, long size) throws IOException;

    VpkCommitResult commit(String sessionId) throws IOException;

    void cancel(String sessionId);
}