package net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IDownloadService（下载队列管理）与 IDownloadTaskDetailService（任务详情）包装成 AI 可调用的 @Tool 方法。
 * 说明：start 属于底层队列接口，不直接暴露 List<DownloadRequest>；这里提供只收用户给定 http(s) 直链的
 *      startDirectDownload，目标目录固定取配置中的 addons 目录，cleanupPattern 不开放给模型。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 downloadMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.converter.DownloadMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadDeleteResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadTask;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadTaskDetail;
import net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj.McpDownloadTaskList;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.domain.download.model.valobj.DownloadRequest;
import net.kick.bis.domain.download.model.valobj.DownloadTask;
import net.kick.bis.domain.download.model.valobj.DownloadTaskDetail;
import net.kick.bis.domain.download.service.IDownloadService;
import net.kick.bis.domain.download.service.IDownloadTaskDetailService;
import net.kick.bis.types.enums.DownloadSortEnum;
import net.kick.bis.types.enums.DownloadSourceEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.List;

/**
 * 下载管理本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "下载管理", summary = "管理 Mod 下载任务、直链下载与下载记录")
@Service
@RequiredArgsConstructor
public class DownloadMcpService {

    private final IDownloadService downloadService;
    private final IDownloadTaskDetailService downloadTaskDetailService;
    private final IConfigStore configStore;

    /**
     * 查询全部下载任务。
     *
     * @param sort      排序字段：filename / title / createdAt / updatedAt；缺省 createdAt
     * @param ascending 是否正序；缺省 false（倒序，最新在前）
     * @return 任务列表（最多前 50 条）
     */
    @Tool(name = "listDownloadTasks",
            description = "查询软件的全部下载任务（库里历史记录 + 当前进程内进行中的任务），返回每个任务的任务 ID、来源、标题、文件名、"
                    + "状态（pending / downloading / completed / failed / cancelled）、进度百分比、已下载/总字节数、速度、错误信息、文件路径等。"
                    + "默认按创建时间倒序（最新在前），最多返回前 50 条（truncated 标记是否截断）。"
                    + "用户问『下载列表』『刚才那个 Mod 下好了吗』『哪些下载失败了』时调用。")
    public McpDownloadTaskList listDownloadTasks(
            @ToolParam(required = false, description = "排序字段：filename（文件名）/ title（Mod 名）/ createdAt（创建时间）/ updatedAt（更新时间）；不传默认 createdAt")
            String sort,
            @ToolParam(required = false, description = "是否正序：true 正序，false 或省略为倒序（最新在前）")
            Boolean ascending) {
        List<DownloadTask> tasks = downloadService.snapshot(
                DownloadSortEnum.fromValue(sort), Boolean.TRUE.equals(ascending));
        log.info("[Tool] listDownloadTasks sort={}, ascending={}, total={}",
                sort, ascending, tasks == null ? 0 : tasks.size());
        return DownloadMcpConverter.toTaskList(tasks);
    }

    /**
     * 按任务 ID 查询单个下载任务。
     */
    @Tool(name = "getDownloadTask",
            description = "按任务 ID 查询单个下载任务的当前状态与进度（用于确认任务是否完成、失败原因、文件保存路径）。"
                    + "taskId 取自 listDownloadTasks 返回的 id 或 startDirectDownload / retryDownload 返回的新任务 ID。")
    public McpDownloadTask getDownloadTask(
            @ToolParam(description = "下载任务 ID")
            String taskId) {
        requireNotBlank(taskId, "taskId");
        DownloadTask task = downloadService.find(taskId);
        if (task == null) {
            throw new IllegalArgumentException("下载任务不存在：" + taskId);
        }
        log.info("[Tool] getDownloadTask taskId={}, status={}", taskId, task.getStatus());
        return DownloadMcpConverter.toTask(task);
    }

    /**
     * 查询下载任务详情（任务 + 本地文件 + Mod 元数据 + 工坊信息）。
     */
    @Tool(name = "getDownloadTaskDetail",
            description = "查询下载任务的详情：任务状态与进度、本地文件是否存在/磁盘大小/修改时间、Mod 元数据（标题、作者、版本、描述、"
                    + "主次标签、VPK 版本与文件数、解析错误）、工坊标签与工坊链接。只返回文字信息，不返回预览图。"
                    + "工坊来源的任务会联网查询工坊详情，可能耗时 1~3 秒。用户想了解已下载 Mod 的作者/版本/内容介绍时调用。")
    public McpDownloadTaskDetail getDownloadTaskDetail(
            @ToolParam(description = "下载任务 ID，取自 listDownloadTasks 返回的 id")
            String taskId) {
        requireNotBlank(taskId, "taskId");
        DownloadTaskDetail detail = downloadTaskDetailService.detail(taskId);
        log.info("[Tool] getDownloadTaskDetail taskId={}, fileExists={}", taskId,
                detail == null ? null : detail.isFileExists());
        return DownloadMcpConverter.toTaskDetail(detail);
    }

    /**
     * 创建直链下载任务，保存到配置的 addons 目录。
     */
    @Tool(name = "startDirectDownload",
            description = "创建一个直链下载任务，把用户明确给出的 http(s) 直链下载到已配置的 addons 目录（只支持直链文件地址，"
                    + "创意工坊页面链接不是直链不能使用；不要自行编造下载地址）。返回新任务 ID，可随后用 getDownloadTask 查看进度。"
                    + "仅在用户明确要求下载某个直链文件并提供了 URL 时调用。")
    public String startDirectDownload(
            @ToolParam(description = "http:// 或 https:// 开头的直链下载地址，必须由用户提供")
            String url,
            @ToolParam(required = false, description = "保存的文件名，建议带扩展名（如 mymod.vpk）；不传则从 URL 路径提取文件名，提取不到会报错")
            String fileName,
            @ToolParam(required = false, description = "标题/展示名称；不传默认使用来源标识")
            String title) {
        requireNotBlank(url, "url");
        String trimmedUrl = url.trim();
        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
            throw new IllegalArgumentException("只支持 http:// 或 https:// 开头的直链下载地址");
        }
        String safeFileName = fileName == null ? "" : fileName.trim();
        if (safeFileName.isBlank()) {
            safeFileName = deriveFileNameFromUrl(trimmedUrl);
        }
        if (safeFileName.isBlank()) {
            throw new IllegalArgumentException("无法从下载地址推导文件名，请传入 fileName（例如 mymod.vpk）");
        }
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        String sourceId = stripExtension(safeFileName);
        if (sourceId.isBlank()) {
            sourceId = "direct-" + System.currentTimeMillis();
        }
        String safeTitle = title == null || title.isBlank() ? sourceId : title.trim();
        DownloadRequest request = DownloadRequest.builder()
                .source(DownloadSourceEnum.DIRECT)
                .sourceId(sourceId)
                .title(safeTitle)
                .fileUrl(trimmedUrl)
                .fileName(safeFileName)
                .saveDir(addonDir.toString())
                .expectedSize(0)
                .cleanupPattern(null)
                .build();
        List<String> taskIds = downloadService.start(List.of(request));
        if (taskIds == null || taskIds.isEmpty()) {
            throw new IllegalStateException("创建下载任务失败：下载地址或目标目录不可用");
        }
        log.info("[Tool] startDirectDownload url={}, fileName={}, taskId={}", trimmedUrl, safeFileName, taskIds.get(0));
        return taskIds.get(0);
    }

    /**
     * 取消下载任务。
     */
    @Tool(name = "cancelDownload",
            description = "取消一个排队中或下载中的任务：排队中直接置为已取消，下载中会在下一个缓冲区周期中止。"
                    + "返回 true 表示成功标记取消，返回 false 表示任务不存在或已结束。已下载完成的文件不会被删除。"
                    + "仅在用户明确要求停止某个下载时调用。")
    public Boolean cancelDownload(
            @ToolParam(description = "要取消的下载任务 ID，取自 listDownloadTasks 返回的 id")
            String taskId) {
        requireNotBlank(taskId, "taskId");
        boolean cancelled = downloadService.cancel(taskId);
        log.info("[Tool] cancelDownload taskId={}, cancelled={}", taskId, cancelled);
        return cancelled;
    }

    /**
     * 重试失败或已取消的下载任务。
     */
    @Tool(name = "retryDownload",
            description = "重试失败或已取消的下载任务：按原下载地址新建任务从 0 开始重新下载（旧记录会被移除），返回新任务 ID。"
                    + "任务不是失败/已取消状态，或原下载地址已失效时会报错。仅在用户明确要求重试某个下载时调用。")
    public String retryDownload(
            @ToolParam(description = "要重试的下载任务 ID，取自 listDownloadTasks 中状态为 failed 或 cancelled 的任务 id")
            String taskId) {
        requireNotBlank(taskId, "taskId");
        String newTaskId = downloadService.retry(taskId);
        log.info("[Tool] retryDownload taskId={}, newTaskId={}", taskId, newTaskId);
        return newTaskId;
    }

    /**
     * 只移除任务记录，不删磁盘文件。
     */
    @Tool(name = "removeDownloadRecord",
            description = "只移除一条下载任务记录，不触碰磁盘上的文件。适用于文件已经不存在，或失败/已取消的任务只想清理列表记录的场景；"
                    + "运行中的任务不能移除。想同时删除磁盘文件请用 deleteDownload。仅在用户明确要求删除某条下载记录时调用。")
    public String removeDownloadRecord(
            @ToolParam(description = "要移除记录的下载任务 ID，取自 listDownloadTasks 返回的 id")
            String taskId) {
        requireNotBlank(taskId, "taskId");
        downloadService.remove(taskId);
        log.info("[Tool] removeDownloadRecord taskId={}", taskId);
        return "已移除下载记录：" + taskId;
    }

    /**
     * 清理全部终态任务记录。
     */
    @Tool(name = "clearFinishedDownloads",
            description = "清理全部已结束（已完成 / 失败 / 已取消）的下载任务记录，返回清理条数；不会删除磁盘文件，运行中的任务不受影响。"
                    + "仅在用户明确要求清空下载历史/清理已结束任务时调用。")
    public int clearFinishedDownloads() {
        int cleared = downloadService.clearFinished();
        log.info("[Tool] clearFinishedDownloads cleared={}", cleared);
        return cleared;
    }

    /**
     * 删除任务对应的磁盘文件。
     */
    @Tool(name = "deleteDownload",
            description = "删除下载任务对应的磁盘文件：工坊来源的文件会移入回收站（可恢复），直链来源直接删除。"
                    + "如果命中多个候选文件，会返回 needChoose=true 与 candidates（每个含 path、文件名、大小、匹配原因、是否高置信度）："
                    + "此时应把候选列给用户确认，再带 chosenPath 重新调用本工具。removeRecord=true 时同时移除任务记录。"
                    + "运行中的任务不能删除。高风险写操作：仅在用户明确要求删除某个已下载文件时调用。")
    public McpDownloadDeleteResult deleteDownload(
            @ToolParam(description = "下载任务 ID，取自 listDownloadTasks 返回的 id")
            String taskId,
            @ToolParam(required = false, description = "用户在候选列表中确认的文件绝对路径；不传表示自动定位")
            String chosenPath,
            @ToolParam(required = false, description = "文件删除成功后是否同时移除任务记录；不传默认 false")
            Boolean removeRecord) {
        requireNotBlank(taskId, "taskId");
        String safeChosenPath = chosenPath == null || chosenPath.isBlank() ? null : chosenPath.trim();
        DownloadDeleteResult result = downloadService.delete(taskId, safeChosenPath, Boolean.TRUE.equals(removeRecord));
        log.info("[Tool] deleteDownload taskId={}, chosenPath={}, removeRecord={}, deleted={}, needChoose={}",
                taskId, safeChosenPath, removeRecord,
                result == null ? null : result.isDeleted(),
                result == null ? null : result.isNeedChoose());
        return DownloadMcpConverter.toDeleteResult(result);
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }

    /** 从 URL 路径中提取最后一段作为文件名（去掉查询串与锚点） */
    private static String deriveFileNameFromUrl(String url) {
        String path = url;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        int fragment = path.indexOf('#');
        if (fragment >= 0) {
            path = path.substring(0, fragment);
        }
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        return name.trim();
    }

    /** 去掉文件扩展名，作为来源标识 */
    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}