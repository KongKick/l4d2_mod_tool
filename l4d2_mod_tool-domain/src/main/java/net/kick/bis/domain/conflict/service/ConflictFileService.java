package net.kick.bis.domain.conflict.service;

/*
 * 文件职责：冲突文件中任意格式条目的预览、替换与导出。
 * 所属层：领域服务层（domain.conflict），由 ConflictFileController 调用。
 * 关键依赖：IVpkContentService（VPK 解码/编辑会话）、VpkArchive（条目基础信息）、VpkPathGuard（路径校验）。
 * 数据流：addons 目录 + 冲突组 VPK 路径 + VPK 内部条目路径 → 校验归属 → 委托 VPK 领域读取/写入 → 返回领域值对象。
 */

import net.kick.bis.domain.conflict.model.valobj.ConflictFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkBspPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkFileData;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkNavPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPhyInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;
import net.kick.bis.domain.vpk.service.IVpkContentService;
import net.kick.bis.domain.vpk.service.support.VpkArchive;
import net.kick.bis.domain.vpk.service.support.VpkPathGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/**
 * 冲突文件多格式预览与替换。
 *
 * <p>与 VPK 浏览页复用同一套解码与编辑能力，但用冲突组给出的 VPK 绝对路径定位目标归档，
 * 避免同名 VPK 在 root/workshop 下按文件名解析到错误 Mod。
 *
 * <p>生命周期：Spring 单例（@Service），无可变字段，可并发调用。
 * <p>线程安全：每次请求独立打开 VpkArchive；编辑会话并发由 VpkContentService 控制。
 */
@Service
public class ConflictFileService implements IConflictFileService {

    @Autowired
    private IVpkContentService vpkContentService;

    @Override
    public ConflictFileInfo info(Path addonDir, String vpkPath, String filePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        String virtualPath = VpkPathGuard.normalizeVirtualPath(filePath);
        try (VpkArchive archive = VpkArchive.open(vpk)) {
            VpkArchive.Entry entry = archive.findByPath(virtualPath);
            if (entry == null) {
                throw new IllegalArgumentException("该 Mod 中不存在此文件：" + virtualPath);
            }
            return ConflictFileInfo.builder()
                    .vpkName(vpk.getFileName().toString())
                    .vpkPath(vpk.toString())
                    .filePath(entry.path())
                    .sizeBytes((long) entry.length() + entry.preload().length)
                    .external(!VpkArchive.isEmbedded(entry))
                    .build();
        }
    }

    @Override
    public VpkFileData file(Path addonDir, String vpkPath, String filePath, int maxBytes) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        String virtualPath = VpkPathGuard.normalizeVirtualPath(filePath);
        return vpkContentService.file(vpk, virtualPath, maxBytes);
    }

    @Override
    public VpkVtfPreview vtf(Path addonDir, String vpkPath, String filePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.vtf(vpk, VpkPathGuard.normalizeVirtualPath(filePath));
    }

    @Override
    public VpkPcfPreview pcf(Path addonDir, String vpkPath, String filePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.pcf(vpk, VpkPathGuard.normalizeVirtualPath(filePath));
    }

    @Override
    public VpkBspPreview bsp(Path addonDir, String vpkPath, String filePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.bsp(vpk, VpkPathGuard.normalizeVirtualPath(filePath));
    }

    @Override
    public VpkNavPreview nav(Path addonDir, String vpkPath, String filePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.nav(vpk, VpkPathGuard.normalizeVirtualPath(filePath));
    }

    @Override
    public VpkModelPreview model(Path addonDir, String vpkPath, String filePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.model(vpk, VpkPathGuard.normalizeVirtualPath(filePath));
    }

    @Override
    public byte[] modelMesh(Path addonDir, String vpkPath, String filePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.modelMesh(vpk, VpkPathGuard.normalizeVirtualPath(filePath));
    }

    @Override
    public VpkVtfPreview modelTexture(Path addonDir, String vpkPath, String texturePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.modelTexture(vpk, VpkPathGuard.normalizeVirtualPath(texturePath));
    }

    @Override
    public VpkPhyInfo phy(Path addonDir, String vpkPath, String filePath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.phy(vpk, VpkPathGuard.normalizeVirtualPath(filePath));
    }

    @Override
    public VpkCommitResult replace(Path addonDir, String vpkPath, String filePath,
                                   InputStream input, long size) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        String virtualPath = VpkPathGuard.normalizeVirtualPath(filePath);
        VpkEditSessionInfo session = vpkContentService.beginEdit(vpk);
        String sessionId = session == null ? null : session.getSessionId();
        if (sessionId == null || !session.isEditable()) {
            String reason = session == null ? null : session.getEditBlockedReason();
            throw new IllegalArgumentException(reason == null || reason.isBlank()
                    ? "当前 Mod 暂不支持编辑" : reason);
        }
        try {
            vpkContentService.replaceEditFile(sessionId, virtualPath, input, size);
            return vpkContentService.commit(sessionId);
        } catch (IOException | RuntimeException e) {
            // 写入或提交失败时丢弃本次临时会话，原 VPK 在提交前不会被替换
            vpkContentService.cancel(sessionId);
            throw e;
        }
    }

    @Override
    public String exportNut(Path addonDir, String vpkPath, String filePath, String targetPath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.exportNut(vpk, null, VpkPathGuard.normalizeVirtualPath(filePath), targetPath);
    }

    @Override
    public String exportObj(Path addonDir, String vpkPath, String filePath, String targetPath) throws IOException {
        Path vpk = VpkPathGuard.requireAllowedVpk(addonDir, vpkPath);
        return vpkContentService.exportObj(vpk, null, VpkPathGuard.normalizeVirtualPath(filePath), targetPath);
    }
}