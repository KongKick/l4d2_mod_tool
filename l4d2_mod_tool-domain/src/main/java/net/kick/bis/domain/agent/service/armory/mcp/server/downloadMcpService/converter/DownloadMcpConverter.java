package net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：把 download 领域对象转换为精简的 MCP DTO：
 *  1. 任务列表最多返回 50 条；
 *  2. 详情不返回 previewImage / previews，描述超过 800 字符截断；
 *  3. 删除结果把候选文件压成 path / fileName / sizeBytes / reason / confident。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadDeleteCandidate;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadDeleteResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadTask;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadTaskDetail;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadTaskList;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.domain.download.model.valobj.DownloadTask;
import net.kick.bis.domain.download.model.valobj.DownloadTaskDetail;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/**
 * 下载工具领域对象 → MCP DTO 转换器。
 */
public final class DownloadMcpConverter {

    /** 返回给模型的任务条数上限 */
    private static final int MAX_TASKS = 50;

    /** 返回给模型的 Mod 描述字符上限 */
    private static final int MAX_DESCRIPTION_CHARS = 800;

    private static final DateTimeFormatter MINUTE_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private DownloadMcpConverter() {
    }

    /**
     * DownloadTask -> McpDownloadTask。
     *
     * @param task 领域任务
     * @return 摘要视图；task 为 null 时返回 null
     */
    public static McpDownloadTask toTask(DownloadTask task) {
        if (task == null) {
            return null;
        }
        McpDownloadTask view = new McpDownloadTask();
        view.setId(task.getId());
        view.setSource(task.getSource() == null ? null : task.getSource().getValue());
        view.setSourceId(task.getSourceId());
        view.setTitle(task.getTitle());
        view.setFilename(task.getFilename());
        view.setFilePath(task.getFilePath());
        view.setFileDeleted(task.isFileDeleted());
        view.setStatus(task.getStatus() == null ? null : task.getStatus().getValue());
        view.setProgress(task.getProgress());
        view.setTotalBytes(task.getTotalBytes());
        view.setDownloadedBytes(task.getDownloadedBytes());
        view.setSpeedBytesPerSec(task.getSpeedBytesPerSec());
        view.setError(task.getError());
        view.setCreatedAt(task.getCreatedAt());
        Long updated = task.getUpdatedAtMillis();
        if (updated != null && updated > 0) {
            view.setUpdatedAt(MINUTE_FMT.format(Instant.ofEpochMilli(updated)));
        }
        return view;
    }

    /**
     * 任务列表 -> McpDownloadTaskList（最多保留前 50 条）。
     *
     * @param tasks 领域任务列表
     * @return 列表视图；tasks 为 null 时按空列表处理
     */
    public static McpDownloadTaskList toTaskList(List<DownloadTask> tasks) {
        McpDownloadTaskList view = new McpDownloadTaskList();
        List<DownloadTask> safe = tasks == null ? List.of() : tasks;
        view.setTotal(safe.size());
        view.setTruncated(safe.size() > MAX_TASKS);
        view.setTasks(safe.stream()
                .filter(Objects::nonNull)
                .limit(MAX_TASKS)
                .map(DownloadMcpConverter::toTask)
                .toList());
        return view;
    }

    /**
     * DownloadTaskDetail -> McpDownloadTaskDetail（不含预览图，描述截断）。
     *
     * @param detail 领域详情
     * @return 详情视图；detail 为 null 时返回 null
     */
    public static McpDownloadTaskDetail toTaskDetail(DownloadTaskDetail detail) {
        if (detail == null) {
            return null;
        }
        McpDownloadTaskDetail view = new McpDownloadTaskDetail();
        view.setTask(toTask(detail.getTask()));
        view.setFileExists(detail.isFileExists());
        view.setDiskSizeBytes(detail.getDiskSizeBytes());
        Long diskModified = detail.getDiskLastModified();
        if (diskModified != null && diskModified > 0) {
            view.setDiskLastModified(MINUTE_FMT.format(Instant.ofEpochMilli(diskModified)));
        }
        view.setMetaAvailable(detail.isMetaAvailable());
        view.setModTitle(detail.getModTitle());
        view.setAuthor(detail.getAuthor());
        view.setVersion(detail.getVersion());
        String description = detail.getDescription();
        if (description != null) {
            if (description.length() > MAX_DESCRIPTION_CHARS) {
                view.setDescription(description.substring(0, MAX_DESCRIPTION_CHARS));
                view.setDescriptionTruncated(true);
            } else {
                view.setDescription(description);
            }
        }
        view.setPrimaryTag(detail.getPrimaryTag());
        view.setSecondaryTags(detail.getSecondaryTags());
        view.setVpkVersion(detail.getVpkVersion());
        view.setFileCount(detail.getFileCount());
        view.setParseError(detail.getParseError());
        view.setWorkshopTags(detail.getWorkshopTags());
        view.setWorkshopUrl(detail.getWorkshopUrl());
        return view;
    }

    /**
     * DownloadDeleteResult -> McpDownloadDeleteResult。
     *
     * @param result 领域删除结果
     * @return 结果视图；result 为 null 时返回 null
     */
    public static McpDownloadDeleteResult toDeleteResult(DownloadDeleteResult result) {
        if (result == null) {
            return null;
        }
        McpDownloadDeleteResult view = new McpDownloadDeleteResult();
        view.setDeleted(result.isDeleted());
        view.setNeedChoose(result.isNeedChoose());
        view.setMessage(result.getMessage());
        List<FileLocateCandidate> candidates = result.getCandidates();
        if (candidates != null) {
            view.setCandidates(candidates.stream()
                    .filter(Objects::nonNull)
                    .map(DownloadMcpConverter::toDeleteCandidate)
                    .toList());
        }
        return view;
    }

    private static McpDownloadDeleteCandidate toDeleteCandidate(FileLocateCandidate candidate) {
        McpDownloadDeleteCandidate view = new McpDownloadDeleteCandidate();
        view.setPath(candidate.getPath());
        view.setFileName(candidate.getFileName());
        view.setSizeBytes(candidate.getSizeBytes());
        view.setReason(candidate.getReason() == null ? null : candidate.getReason().getDesc());
        view.setConfident(candidate.isConfident());
        return view;
    }
}