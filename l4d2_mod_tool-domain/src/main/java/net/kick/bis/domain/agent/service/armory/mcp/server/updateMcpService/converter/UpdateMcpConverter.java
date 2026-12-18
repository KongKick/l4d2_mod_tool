package net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：版本检查/下载源/下载进度领域对象转为 MCP 视图；更新说明超过 2000 字符截断。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj.McpUpdateCheckResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj.McpUpdateMirror;
import net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj.McpUpdateMirrors;
import net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj.McpUpdateProgress;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.model.valobj.UpdateMirror;
import net.kick.bis.domain.update.model.valobj.UpdateProgress;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 更新领域对象 → MCP 返回对象。
 */
public final class UpdateMcpConverter {

    private static final int MAX_NOTES_CHARS = 2000;

    private UpdateMcpConverter() {
    }

    public static McpUpdateCheckResult toCheckResult(UpdateCheckResult source) {
        if (source == null) {
            return null;
        }
        String notes = source.getNotes();
        boolean truncated = false;
        if (notes != null && notes.length() > MAX_NOTES_CHARS) {
            notes = notes.substring(0, MAX_NOTES_CHARS) + "…";
            truncated = true;
        }
        return McpUpdateCheckResult.builder()
                .state(source.getState() == null ? null : source.getState().getValue())
                .stateDesc(source.getState() == null ? null : source.getState().getDesc())
                .latestVersion(source.getLatestVersion())
                .releaseUrl(source.getReleaseUrl())
                .assetName(source.getAssetName())
                .assetUrl(source.getAssetUrl())
                .assetSize(source.getAssetSize())
                .publishedAt(source.getPublishedAt())
                .notes(notes)
                .notesTruncated(truncated)
                .message(source.getMessage())
                .build();
    }

    public static McpUpdateMirrors toMirrors(List<UpdateMirror> source, boolean probed) {
        List<UpdateMirror> all = source == null ? List.of() : source.stream().filter(Objects::nonNull).toList();
        List<McpUpdateMirror> mirrors = new ArrayList<>();
        for (UpdateMirror mirror : all) {
            mirrors.add(McpUpdateMirror.builder()
                    .label(mirror.getLabel())
                    .url(mirror.getUrl())
                    .direct(mirror.isDirect())
                    .latencyMs(mirror.getLatencyMs())
                    .build());
        }
        return McpUpdateMirrors.builder().probed(probed).mirrors(mirrors).build();
    }

    public static McpUpdateProgress toProgress(UpdateProgress source) {
        if (source == null) {
            return null;
        }
        return McpUpdateProgress.builder()
                .stage(source.getStage())
                .message(source.getMessage())
                .percent(source.getPercent())
                .downloadedBytes(source.getDownloadedBytes())
                .totalBytes(source.getTotalBytes())
                .speedBytesPerSec(source.getSpeedBytesPerSec())
                .fileName(source.getFileName())
                .version(source.getVersion())
                .filePath(source.getFilePath())
                .error(source.getError())
                .build();
    }
}