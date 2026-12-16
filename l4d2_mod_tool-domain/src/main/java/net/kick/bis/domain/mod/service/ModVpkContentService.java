package net.kick.bis.domain.mod.service;

/*
 * 文件职责：把 Mod 文件名解析为真实 VPK 路径后，委托 VPK 浏览/编辑领域服务。
 * 所属领域：mod。
 * 关键依赖：ModFileLocator、IVpkContentService。
 * 边界：Controller 只传 fileName，不允许传磁盘路径；路径安全规则集中在本服务与 ModFileLocator。
 */

import net.kick.bis.domain.mod.service.support.ModFileLocator;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkFileData;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;
import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;
import net.kick.bis.domain.vpk.service.IVpkContentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Mod VPK 内容服务。
 *
 * <p>生命周期：Spring 单例（@Service）。
 * 线程安全：无实例可变状态；编辑会话状态在 IVpkContentService 内部管理。
 */
@Service
public class ModVpkContentService implements IModVpkContentService {

    @Autowired
    private IVpkContentService vpkContentService;

    @Override
    public VpkContent content(String addonDir, String fileName) throws IOException {
        return vpkContentService.content(resolve(addonDir, fileName));
    }

    @Override
    public VpkFileData file(String addonDir, String fileName, String entryPath, int maxBytes) throws IOException {
        return vpkContentService.file(resolve(addonDir, fileName), entryPath, maxBytes);
    }

    @Override
    public VpkTextFile text(String addonDir, String fileName, String entryPath, int maxBytes) throws IOException {
        return vpkContentService.text(resolve(addonDir, fileName), entryPath, maxBytes);
    }

    @Override
    public VpkVtfPreview vtf(String addonDir, String fileName, String entryPath) throws IOException {
        return vpkContentService.vtf(resolve(addonDir, fileName), entryPath);
    }

    @Override
    public VpkPcfPreview pcf(String addonDir, String fileName, String entryPath) throws IOException {
        return vpkContentService.pcf(resolve(addonDir, fileName), entryPath);
    }

    @Override
    public VpkEditSessionInfo beginEdit(String addonDir, String fileName) throws IOException {
        return vpkContentService.beginEdit(resolve(addonDir, fileName));
    }

    @Override
    public VpkTextFile readEditText(String sessionId, String entryPath) throws IOException {
        return vpkContentService.readEditText(sessionId, entryPath);
    }

    @Override
    public VpkFileData readEditFile(String sessionId, String entryPath, int maxBytes) throws IOException {
        return vpkContentService.readEditFile(sessionId, entryPath, maxBytes);
    }

    @Override
    public VpkVtfPreview readEditVtf(String sessionId, String entryPath) throws IOException {
        return vpkContentService.readEditVtf(sessionId, entryPath);
    }

    @Override
    public VpkPcfPreview readEditPcf(String sessionId, String entryPath) throws IOException {
        return vpkContentService.readEditPcf(sessionId, entryPath);
    }

    @Override
    public VpkEditFileInfo writeEditText(String sessionId, String entryPath,
                                         String content, String encoding, String newline) throws IOException {
        return vpkContentService.writeEditText(sessionId, entryPath, content, encoding, newline);
    }

    @Override
    public VpkEditFileInfo replaceEditFile(String sessionId, String entryPath,
                                           InputStream input, long size) throws IOException {
        return vpkContentService.replaceEditFile(sessionId, entryPath, input, size);
    }

    @Override
    public String exportNut(String addonDir, String fileName, String sessionId,
                            String entryPath, String targetPath) throws IOException {
        return vpkContentService.exportNut(resolve(addonDir, fileName), sessionId, entryPath, targetPath);
    }

    @Override
    public VpkCommitResult commit(String sessionId) throws IOException {
        return vpkContentService.commit(sessionId);
    }

    @Override
    public void cancel(String sessionId) {
        vpkContentService.cancel(sessionId);
    }

    private Path resolve(String addonDir, String fileName) {
        ModFileLocator.requireSafeFileName(fileName);
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        return ModFileLocator.locate(root, fileName);
    }
}