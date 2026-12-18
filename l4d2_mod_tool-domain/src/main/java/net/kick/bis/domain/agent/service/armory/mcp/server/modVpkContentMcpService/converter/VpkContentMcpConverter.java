package net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：VPK 内容/文本/编辑会话等返回值转为 MCP 精简视图：
 *  1. 目录条目最多 150 条，支持 pathKeyword 过滤；
 *  2. 文本预览最多 8000 字符，超出标记 contentTruncated；
 *  3. 编辑会话与工作区文件信息直接映射。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkContent;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkContentEntry;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkEditFileInfo;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkEditSession;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkTextFile;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkContentEntry;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * VPK 内容领域对象 → MCP 返回对象。
 */
public final class VpkContentMcpConverter {

    /** 目录条目返回上限 */
    private static final int MAX_ENTRIES = 150;

    /** 文本字符返回上限 */
    private static final int MAX_TEXT_CHARS = 8000;

    private VpkContentMcpConverter() {
    }

    public static McpVpkContent toContent(VpkContent source, String pathKeyword) {
        if (source == null) {
            return McpVpkContent.builder().build();
        }
        String keyword = pathKeyword == null || pathKeyword.isBlank()
                ? null : pathKeyword.trim().toLowerCase(Locale.ROOT);
        List<VpkContentEntry> sourceEntries = source.getEntries() == null ? List.of() : source.getEntries();
        List<McpVpkContentEntry> matched = new ArrayList<>();
        for (VpkContentEntry entry : sourceEntries) {
            if (entry == null) {
                continue;
            }
            if (keyword != null && (entry.getPath() == null
                    || !entry.getPath().toLowerCase(Locale.ROOT).contains(keyword))) {
                continue;
            }
            matched.add(McpVpkContentEntry.builder()
                    .path(entry.getPath())
                    .sizeBytes(entry.getSizeBytes())
                    .external(entry.isExternal())
                    .build());
        }
        int matchedCount = matched.size();
        List<McpVpkContentEntry> entries = matched.size() > MAX_ENTRIES
                ? new ArrayList<>(matched.subList(0, MAX_ENTRIES))
                : matched;
        return McpVpkContent.builder()
                .version(source.getVersion())
                .fileCount(source.getFileCount())
                .totalBytes(source.getTotalBytes())
                .editable(source.isEditable())
                .editBlockedReason(source.getEditBlockedReason())
                .serviceTruncated(source.isTruncated())
                .matchedCount(matchedCount)
                .entriesReturned(entries.size())
                .entriesTruncated(source.isTruncated() || matchedCount > entries.size())
                .entries(entries)
                .build();
    }

    public static McpVpkTextFile toTextFile(VpkTextFile source) {
        if (source == null) {
            return null;
        }
        String content = source.getContent();
        boolean contentTruncated = false;
        int contentLength = 0;
        if (content != null) {
            contentLength = content.length();
            if (content.length() > MAX_TEXT_CHARS) {
                content = content.substring(0, MAX_TEXT_CHARS);
                contentTruncated = true;
            }
        }
        return McpVpkTextFile.builder()
                .path(source.getPath())
                .encoding(source.getEncoding())
                .newline(source.getNewline())
                .sizeBytes(source.getSizeBytes())
                .sourceTruncated(source.isTruncated())
                .contentLength(contentLength)
                .content(content)
                .contentTruncated(contentTruncated)
                .build();
    }

    public static McpVpkEditSession toEditSession(VpkEditSessionInfo source) {
        if (source == null) {
            return McpVpkEditSession.builder().build();
        }
        return McpVpkEditSession.builder()
                .sessionId(source.getSessionId())
                .fileName(source.getFileName())
                .editable(source.isEditable())
                .editBlockedReason(source.getEditBlockedReason())
                .dirtyCount(source.getDirtyCount())
                .build();
    }

    public static McpVpkEditFileInfo toEditFileInfo(VpkEditFileInfo source) {
        if (source == null) {
            return McpVpkEditFileInfo.builder().build();
        }
        return McpVpkEditFileInfo.builder()
                .path(source.getPath())
                .sizeBytes(source.getSizeBytes())
                .dirtyCount(source.getDirtyCount())
                .build();
    }
}