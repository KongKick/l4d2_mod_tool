package net.kick.bis.domain.agent.service.armory.mcp.server.modVpkEditMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IModVpkContentService 中基于编辑会话的写操作包装成 AI 可调用的 @Tool 方法：
 *      开启会话 → 读取工作区文本 / 写入文本 / 替换文件 → 提交重建 VPK 或取消会话。
 * 说明：readEditFile / readEditModelMesh 返回二进制字节不暴露；readEditVtf/Pcf/Bsp/Nav/Model/ModelTexture/Phy
 *      是会话内预览变体，为了控制工具数量不单独暴露（可先提交后用 modVpkContentMcpService 的预览工具查看，
 *      或仅对文本编辑流程使用本服务）。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 modVpkEditMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.converter.ConflictMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpVpkCommitResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.converter.VpkContentMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkEditFileInfo;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkEditSession;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkTextFile;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.service.IModVpkContentService;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Set;

/**
 * Mod VPK 编辑会话本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "VPK 编辑", summary = "创建编辑会话，修改 VPK 内文本与文件并提交")
@Service
@RequiredArgsConstructor
public class ModVpkEditMcpService {

    private static final Set<String> SUPPORTED_ENCODINGS =
            Set.of("utf-8", "utf-8-bom", "utf-16le", "utf-16be", "gb18030");

    private final IModVpkContentService modVpkContentService;
    private final IConfigStore configStore;

    /**
     * 开启 VPK 编辑会话。
     */
    @Tool(name = "beginVpkEdit",
            description = "为指定 Mod（VPK）开启一个编辑会话，返回 sessionId、是否可编辑及不可编辑原因（仅 VPK v1 单卷支持编辑）。"
                    + "会话是写时复制的工作区：修改先写入工作区，必须调用 commitVpkEdit 才会真正重建 VPK，或调用 cancelVpkEdit 丢弃；"
                    + "会话 2 小时无操作自动过期。写操作前置步骤：仅在用户明确要求修改某个 Mod 内部文件时调用。")
    public McpVpkEditSession beginVpkEdit(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk，仅文件名不带路径），取自 listMods 返回的 fileName")
            String fileName) {
        requireNotBlank(fileName, "fileName");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            VpkEditSessionInfo info = modVpkContentService.beginEdit(addonDir.toString(), fileName.trim());
            log.info("[Tool] beginVpkEdit fileName={}, editable={}, sessionId={}",
                    fileName, info == null ? null : info.isEditable(), info == null ? null : info.getSessionId());
            return VpkContentMcpConverter.toEditSession(info);
        } catch (IOException e) {
            throw wrap("开启 VPK 编辑会话", e);
        }
    }

    /**
     * 读取编辑会话中的文本（优先工作区版本）。
     */
    @Tool(name = "readVpkEditText",
            description = "读取编辑会话中的文本文件（优先返回工作区中修改后的版本，未修改则读原 VPK）；加密 .nuc 会自动解密。"
                    + "返回内容、编码、换行方式，原文超过 8000 字符截断并标记 contentTruncated。"
                    + "用于编辑前读取原文（保留 encoding / newline）或写入后校验内容。")
    public McpVpkTextFile readVpkEditText(
            @ToolParam(description = "编辑会话 ID，取自 beginVpkEdit 返回的 sessionId")
            String sessionId,
            @ToolParam(description = "VPK 内部文本文件路径，取自 getVpkContent 返回的 entries[].path，大小写不敏感")
            String entryPath) {
        requireNotBlank(sessionId, "sessionId");
        requireNotBlank(entryPath, "entryPath");
        try {
            VpkTextFile file = modVpkContentService.readEditText(sessionId.trim(), entryPath.trim());
            return VpkContentMcpConverter.toTextFile(file);
        } catch (IOException e) {
            throw wrap("读取编辑会话文本", e);
        }
    }

    /**
     * 把文本写入编辑工作区。
     */
    @Tool(name = "writeVpkEditText",
            description = "把修改后的完整文本写入编辑会话工作区（尚未写入 VPK，需 commitVpkEdit 才生效）：支持 .vpk 内已有文本文件或 .nuc 脚本"
                    + "（.nuc 写回时自动重新加密）。content 必须是完整文本：若 readVpkEditText 返回 contentTruncated=true，说明内容未完整展示，"
                    + "不要整段覆盖；encoding 传读取时返回的 encoding（utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030），"
                    + "newline 传返回的 newline（crlf / lf），避免中文乱码或换行被改坏。写操作：仅在用户明确要求修改该文件内容时调用。")
    public McpVpkEditFileInfo writeVpkEditText(
            @ToolParam(description = "编辑会话 ID，取自 beginVpkEdit 返回的 sessionId")
            String sessionId,
            @ToolParam(description = "VPK 内部文本文件路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath,
            @ToolParam(description = "写入文件工作区的完整文本内容（不要用被截断的内容覆盖）")
            String content,
            @ToolParam(required = false, description = "保存编码：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030；不传默认 utf-8，建议传 readVpkEditText 返回的 encoding")
            String encoding,
            @ToolParam(required = false, description = "换行方式：crlf 或 lf；不传默认 lf，建议传 readVpkEditText 返回的 newline")
            String newline) {
        requireNotBlank(sessionId, "sessionId");
        requireNotBlank(entryPath, "entryPath");
        if (content == null) {
            throw new IllegalArgumentException("content 不能为空");
        }
        String safeEncoding = encoding == null || encoding.isBlank()
                ? "utf-8" : encoding.trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_ENCODINGS.contains(safeEncoding)) {
            throw new IllegalArgumentException("不支持的编码：" + encoding
                    + "；可选：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030");
        }
        String safeNewline = newline == null || newline.isBlank()
                ? "lf" : newline.trim().toLowerCase(Locale.ROOT);
        if (!"crlf".equals(safeNewline) && !"lf".equals(safeNewline)) {
            throw new IllegalArgumentException("newline 只能是 crlf 或 lf");
        }
        try {
            VpkEditFileInfo info = modVpkContentService.writeEditText(sessionId.trim(), entryPath.trim(),
                    content, safeEncoding, safeNewline);
            log.info("[Tool] writeVpkEditText sessionId={}, entryPath={}, encoding={}, newline={}, size={}",
                    sessionId, entryPath, safeEncoding, safeNewline, info == null ? null : info.getSizeBytes());
            return VpkContentMcpConverter.toEditFileInfo(info);
        } catch (IOException e) {
            throw wrap("写入编辑会话文本", e);
        }
    }

    /**
     * 用本机文件替换编辑会话中的已有条目。
     */
    @Tool(name = "replaceVpkEditFile",
            description = "用本机磁盘上的一个文件替换编辑会话工作区中【已有且内嵌】的 VPK 条目（不新增文件，暂不支持外部卷条目），"
                    + "写入工作区后仍需 commitVpkEdit 才会重建 VPK。适用于替换模型、贴图、二进制脚本等任意类型文件。"
                    + "写操作：仅在用户明确要求替换某个 Mod 内文件，并给出了本机新文件绝对路径时调用。")
    public McpVpkEditFileInfo replaceVpkEditFile(
            @ToolParam(description = "编辑会话 ID，取自 beginVpkEdit 返回的 sessionId")
            String sessionId,
            @ToolParam(description = "VPK 内部要替换的已有条目路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath,
            @ToolParam(description = "本机上用于替换的新文件绝对路径（由用户提供，必须真实存在），例如 D:\\mymod\\model.mdl")
            String sourceFilePath) {
        requireNotBlank(sessionId, "sessionId");
        requireNotBlank(entryPath, "entryPath");
        requireNotBlank(sourceFilePath, "sourceFilePath");
        Path source = Paths.get(sourceFilePath.trim());
        if (!Files.isRegularFile(source)) {
            throw new IllegalArgumentException("用于替换的文件不存在或不是普通文件：" + sourceFilePath);
        }
        try (InputStream input = Files.newInputStream(source)) {
            VpkEditFileInfo info = modVpkContentService.replaceEditFile(sessionId.trim(), entryPath.trim(),
                    input, Files.size(source));
            log.info("[Tool] replaceVpkEditFile sessionId={}, entryPath={}, source={}, size={}",
                    sessionId, entryPath, source, info == null ? null : info.getSizeBytes());
            return VpkContentMcpConverter.toEditFileInfo(info);
        } catch (IOException e) {
            throw wrap("替换 VPK 文件", e);
        }
    }

    /**
     * 提交编辑会话并重建 VPK。
     */
    @Tool(name = "commitVpkEdit",
            description = "提交编辑会话：把工作区中所有修改应用回 VPK 并重建文件，替换前会在同目录自动生成 .bak 备份（已有 .bak 时追加时间戳），"
                    + "成功后会话关闭。只影响这一个 VPK；会话没有任何修改时会报错。"
                    + "写操作：仅在用户确认要保存对该 Mod 的修改时调用。")
    public McpVpkCommitResult commitVpkEdit(
            @ToolParam(description = "编辑会话 ID，取自 beginVpkEdit 返回的 sessionId")
            String sessionId) {
        requireNotBlank(sessionId, "sessionId");
        try {
            VpkCommitResult result = modVpkContentService.commit(sessionId.trim());
            log.info("[Tool] commitVpkEdit sessionId={}, fileName={}, dirtyCount={}, backup={}",
                    sessionId,
                    result == null ? null : result.getFileName(),
                    result == null ? null : result.getDirtyCount(),
                    result == null ? null : result.getBackupPath());
            return ConflictMcpConverter.toCommitResult(result);
        } catch (IOException e) {
            throw wrap("提交 VPK 编辑", e);
        }
    }

    /**
     * 取消编辑会话。
     */
    @Tool(name = "cancelVpkEdit",
            description = "取消编辑会话并丢弃工作区中所有未提交的修改，原 VPK 不受影响。用户放弃修改或编辑出错需要放弃时调用。")
    public String cancelVpkEdit(
            @ToolParam(description = "编辑会话 ID，取自 beginVpkEdit 返回的 sessionId")
            String sessionId) {
        requireNotBlank(sessionId, "sessionId");
        modVpkContentService.cancel(sessionId.trim());
        log.info("[Tool] cancelVpkEdit sessionId={}", sessionId);
        return "已取消编辑会话并丢弃未提交修改：" + sessionId.trim();
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }

    private static IllegalStateException wrap(String action, IOException e) {
        String message = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
        return new IllegalStateException(action + "失败：" + message, e);
    }
}