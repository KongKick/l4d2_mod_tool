package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IConflictTextService（冲突文件文本预览与保存）包装成 AI 可调用的 @Tool 方法。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 conflictTextMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.converter.ConflictMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpConflictTextPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpVpkCommitResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;
import net.kick.bis.domain.conflict.service.IConflictTextService;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 冲突文件文本预览与保存本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "冲突文本", summary = "读取并保存冲突文件中的文本内容")
@Service
@RequiredArgsConstructor
public class ConflictTextMcpService {

    private final IConflictTextService conflictTextService;
    private final IConfigStore configStore;

    /**
     * 读取指定 VPK 中某个文本条目的内容。
     *
     * @param vpkPath  VPK 绝对路径（来自 checkConflicts）
     * @param filePath VPK 内部相对路径（来自 checkConflicts）
     * @return 文本预览（超长内容截断并标记 contentTruncated）
     * 异常：参数为空抛 IllegalArgumentException；目录未配置/不存在抛 IllegalStateException；读取失败包装为 IllegalStateException
     * 副作用：只读打开 VPK，不修改文件
     */
    @Tool(name = "readConflictText",
            description = "读取某个冲突文件在指定 Mod（VPK）中的文本内容，例如 addoninfo.txt、.vmt、.txt、.cfg 等，"
                    + "返回解码后的文本、编码、换行方式、字节数与行数。原文超过 8000 字符时只返回前 8000 字符并标记 contentTruncated。"
                    + "用户想对比冲突文件在不同 Mod 里写了什么、或查看某个 Mod 中某文本文件的内容时调用；"
                    + "vpkPath 和 filePath 必须取自 checkConflicts 返回的 vpkFiles[].path 和 files[]。")
    public McpConflictTextPreview readConflictText(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部相对路径，取自 checkConflicts 返回的 files，大小写不敏感")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ConflictTextPreview preview = conflictTextService.read(addonDir, vpkPath, filePath);
            log.info("[Tool] readConflictText vpkPath={}, filePath={}", vpkPath, filePath);
            return ConflictMcpConverter.toTextPreview(preview);
        } catch (IOException e) {
            throw new IllegalStateException("读取冲突文本失败：" + e.getMessage(), e);
        }
    }

    /**
     * 把完整文本写回指定 VPK 中已有文本条目并重建 VPK（自动生成 .bak 备份）。
     *
     * @param vpkPath  VPK 绝对路径
     * @param filePath VPK 内部相对路径
     * @param content  完整文本内容
     * @param encoding 编码标识，缺省为 utf-8
     * @param newline  换行方式 crlf / lf，缺省为 lf
     * @return VPK 重建结果
     * 异常：参数校验失败抛 IllegalArgumentException；写入失败包装为 IllegalStateException
     * 副作用：覆盖写入指定 VPK，并在同目录生成 .bak 备份；只影响该 VPK
     */
    @Tool(name = "saveConflictText",
            description = "把修改后的完整文本写回指定 Mod（VPK）中的已有文本条目，并立即重建该 VPK；提交前会在同目录自动生成 .bak 备份，"
                    + "只影响这一个 VPK。写操作：仅在用户明确要求修改某个 Mod 里这个文件的内容时才调用。"
                    + "content 必须是完整文本：如果 readConflictText 返回 contentTruncated=true，说明内容没有完整展示，不要整段覆盖写回；"
                    + "encoding 传 readConflictText 返回的 encodingId，newline 传返回的 newline，避免编码或换行被改坏。")
    public McpVpkCommitResult saveConflictText(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path 或 readConflictText 返回的 vpkPath")
            String vpkPath,
            @ToolParam(description = "VPK 内部相对路径，取自 readConflictText 返回的 filePath")
            String filePath,
            @ToolParam(description = "修改后的完整文本内容")
            String content,
            @ToolParam(required = false, description = "保存编码标识：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030；不传默认 utf-8，建议传 readConflictText 返回的 encodingId")
            String encoding,
            @ToolParam(required = false, description = "换行方式：crlf 或 lf；不传默认 lf，建议传 readConflictText 返回的 newline")
            String newline) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        if (content == null) {
            throw new IllegalArgumentException("content 不能为空");
        }
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            VpkCommitResult result = conflictTextService.save(addonDir, vpkPath, filePath, content, encoding, newline);
            log.info("[Tool] saveConflictText vpkPath={}, filePath={}, encoding={}, newline={}",
                    vpkPath, filePath, encoding, newline);
            return ConflictMcpConverter.toCommitResult(result);
        } catch (IOException e) {
            throw new IllegalStateException("保存冲突文本失败：" + e.getMessage(), e);
        }
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}