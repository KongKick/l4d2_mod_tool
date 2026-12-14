package net.kick.bis.domain.download.service;

/*
 * 文件职责：通用后台下载实现：任务生命周期、临时文件、进度事件、落盘命名与清理。
 * 所属领域：download（公共下载管理模块），不感知资源类型，工坊 / 直链等来源共用。
 * 关键依赖：IHttpStreamClient（流式响应，支持按优选 IP 拨号）、固定线程池、ConcurrentHashMap 活跃任务表、
 *          IDownloadTaskRepository（SQLite download_task 表）、IDownloadEventPublisher（SSE 广播）、
 *          DataDirs（临时文件目录）、INetworkAccelerationService（Steam CDN 优选 IP）。
 * 数据流：DownloadRequest.fileUrl → <数据目录>/download-temp/<taskId>.part → 成功后移动到 saveDir/fileName；
 *         状态变化写库并广播，下载中高频进度只留在内存。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.download.adapter.port.IDownloadEventPublisher;
import net.kick.bis.domain.download.adapter.port.IDownloadedFileDeleter;
import net.kick.bis.domain.download.adapter.repository.IDownloadTaskRepository;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteContext;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.domain.download.model.valobj.DownloadLocateQuery;
import net.kick.bis.domain.download.model.valobj.DownloadRecord;
import net.kick.bis.domain.download.model.valobj.DownloadRequest;
import net.kick.bis.domain.download.model.valobj.DownloadTask;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import net.kick.bis.domain.download.service.deleter.DownloadFileDeleterFactory;
import net.kick.bis.domain.download.service.locator.DownloadFileLocator;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient;
import net.kick.bis.domain.network.adapter.port.IHttpStreamClient.HttpStreamResponse;
import net.kick.bis.domain.network.service.INetworkAccelerationService;
import net.kick.bis.domain.workshop.service.IWorkshopMetaService;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.DataDirs;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.common.StrConstants;
import net.kick.bis.types.enums.DownloadSourceEnum;
import net.kick.bis.types.enums.DownloadSortEnum;
import net.kick.bis.types.enums.DownloadTaskStatusEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 通用下载服务：线程池 + 临时文件 + 进度事件。
 *
 * <p>文件名规则由调用方给出（{@link DownloadRequest#getFileName()}）；为空时用来源标识拼扩展名。
 * 下载先写临时文件，成功后移动到目标目录，避免中断留下半成品。
 *
 * <p>生命周期：Spring 单例（@Service）；构造时创建 4 线程守护线程池，进程退出前不关闭。
 * 线程安全：活跃任务表为 ConcurrentHashMap，单任务字段读写用 synchronized(task) 保护；
 * 取消标记 cancelled 为 volatile。HTTP 客户端跨任务共享。
 *
 * <p>持有的可变状态：{@link #tasks}（仅本次进程内仍活跃的任务，终态由数据库承载）。
 */
@Slf4j
@Service
public class DownloadService implements IDownloadService {

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final long PROGRESS_INTERVAL_NANOS = 200_000_000L;
    private static final int DEFAULT_POOL_SIZE = 4;

    @Autowired
    private IDownloadEventPublisher eventPublisher;

    @Autowired
    private IDownloadTaskRepository downloadTaskRepository;

    @Autowired
    private DownloadFileLocator fileLocator;

    /** 删除器工厂：按来源分派具体删除实现，索引维护在工厂内部 */
    @Autowired
    private DownloadFileDeleterFactory deleterFactory;

    /** 流式 HTTP 客户端：Steam CDN 链接按当前优选 IP 拨号，其他链接走系统 DNS */
    @Autowired
    private IHttpStreamClient httpStreamClient;

    /** 网络加速服务：任务创建时解析当前优选 IP，重试时也会重新取一次 */
    @Autowired
    private INetworkAccelerationService networkAccelerationService;

    /** 工坊元数据：工坊来源下载完成后异步写 .meta，不影响任务完成状态 */
    @Autowired
    private IWorkshopMetaService workshopMetaService;

    private final ExecutorService pool = Executors.newFixedThreadPool(DEFAULT_POOL_SIZE, runnable -> {
        Thread thread = new Thread(runnable, "download-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, TaskState> tasks = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();

    @Override
    public List<String> start(List<DownloadRequest> requests) {
        List<String> ids = new ArrayList<>();
        if (requests == null || requests.isEmpty()) {
            return ids;
        }
        for (DownloadRequest request : requests) {
            if (!isAcceptable(request)) {
                continue;
            }
            ids.add(submit(request));
        }
        return ids;
    }

    /**
     * 建任务并提交下载：写内存表、落库、广播 pending。
     *
     * @param request 已通过 {@link #isAcceptable(DownloadRequest)} 校验的请求
     * @return 新任务 ID
     * 副作用：写内存任务表与 download_task 表，广播 pending 事件，提交后台下载
     */
    private String submit(DownloadRequest request) {
        String sourceId = StringUtils.defaultIfBlank(request.getSourceId(), "unknown");
        String id = System.currentTimeMillis() + "-" + sequence.incrementAndGet();

        TaskState task = new TaskState();
        task.id = id;
        task.source = request.getSource() == null ? DownloadSourceEnum.OTHER : request.getSource();
        task.sourceId = sourceId;
        task.title = StringUtils.defaultIfBlank(request.getTitle(), sourceId);
        task.fileUrl = request.getFileUrl();
        task.preferredIp = networkAccelerationService.preferredIpFor(request.getFileUrl());
        task.filename = buildFilename(sourceId, request.getFileName());
        task.expectedSize = request.getExpectedSize();
        task.saveDir = request.getSaveDir();
        task.cleanupPattern = request.getCleanupPattern();
        task.createdAtMillis = System.currentTimeMillis();
        task.createdAt = LocalDateTime.now().format(TIME_FORMATTER);

        tasks.put(id, task);
        persist(task);
        publish(task);
        pool.submit(() -> run(task));
        return id;
    }

    /** 请求可用性：非空、有下载地址与目标目录、地址是 http(s) */
    private boolean isAcceptable(DownloadRequest request) {
        if (request == null || StringUtils.isBlank(request.getFileUrl())
                || StringUtils.isBlank(request.getSaveDir())) {
            return false;
        }
        return request.getFileUrl().startsWith("http://") || request.getFileUrl().startsWith("https://");
    }

    @Override
    public List<DownloadTask> snapshot() {
        return snapshot(DownloadSortEnum.CREATED_AT, false);
    }

    /**
     * 返回全部任务（库中历史 + 本次进程内活跃），按指定字段与方向排序。
     *
     * <p>排序在合并后的内存列表上完成：活跃任务带实时进度，历史任务来自库，
     * 统一排序才能保证两者按同一规则交错展示。
     *
     * @param sort      排序字段：文件名 / Mod 名 / 创建时间 / 更新时间；null 按创建时间
     * @param ascending true 正序 / false 倒序；时间缺失的记录固定排最后
     * @return 任务快照列表
     * 副作用：读 download_task 表；读取活跃任务时持任务锁
     */
    @Override
    public List<DownloadTask> snapshot(DownloadSortEnum sort, boolean ascending) {
        Map<String, DownloadTask> merged = new LinkedHashMap<>();
        for (DownloadRecord record : downloadTaskRepository.findAll()) {
            merged.put(record.getId(), toTask(record));
        }
        // 活跃任务覆盖库中记录，保证进度实时
        for (TaskState task : tasks.values()) {
            merged.put(task.id, toTask(task));
        }
        List<DownloadTask> result = new ArrayList<>(merged.values());
        sortTasks(result, sort, ascending);
        return result;
    }

    /**
     * 按 ID 查询单个任务：活跃任务优先，其次库中历史记录。
     *
     * @param taskId 任务 ID
     * @return 任务快照；ID 为空或任务不存在时返回 null
     * 副作用：读 download_task 表；读取活跃任务时持任务锁
     */
    @Override
    public DownloadTask find(String taskId) {
        if (StringUtils.isBlank(taskId)) {
            return null;
        }
        TaskState active = tasks.get(taskId);
        if (active != null) {
            return toTask(active);
        }
        DownloadRecord record = downloadTaskRepository.findById(taskId);
        return record == null ? null : toTask(record);
    }

    /**
     * 按请求的列表顺序排序。
     *
     * @param list      待排序列表（原地排序）
     * @param sort      排序字段；null 按创建时间
     * @param ascending true 正序 / false 倒序
     */
    private void sortTasks(List<DownloadTask> list, DownloadSortEnum sort, boolean ascending) {
        DownloadSortEnum field = sort == null ? DownloadSortEnum.CREATED_AT : sort;
        int dir = ascending ? 1 : -1;
        Comparator<DownloadTask> byName = (a, b) ->
                dir * compareNullable(a.getFilename(), b.getFilename());
        if (field == DownloadSortEnum.FILE_NAME) {
            list.sort(byName);
            return;
        }
        if (field == DownloadSortEnum.TITLE) {
            list.sort((a, b) -> {
                int cmp = dir * compareNullable(a.getTitle(), b.getTitle());
                return cmp != 0 ? cmp : byName.compare(a, b);
            });
            return;
        }
        if (field == DownloadSortEnum.UPDATED_AT) {
            list.sort((a, b) -> {
                Long at = a.getUpdatedAtMillis();
                Long bt = b.getUpdatedAtMillis();
                if (at == null && bt == null) {
                    return byName.compare(a, b);
                }
                if (at == null) {
                    return 1;
                }
                if (bt == null) {
                    return -1;
                }
                int cmp = dir * Long.compare(at, bt);
                return cmp != 0 ? cmp : byName.compare(a, b);
            });
            return;
        }
        list.sort((a, b) -> {
            Long at = a.getCreatedAtMillis();
            Long bt = b.getCreatedAtMillis();
            if (at == null && bt == null) {
                return byName.compare(a, b);
            }
            if (at == null) {
                return 1;
            }
            if (bt == null) {
                return -1;
            }
            int cmp = dir * Long.compare(at, bt);
            return cmp != 0 ? cmp : byName.compare(a, b);
        });
    }

    /** 两个可空字符串比较：null 视为最小，忽略大小写 */
    private static int compareNullable(String a, String b) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return -1;
        }
        if (b == null) {
            return 1;
        }
        return a.compareToIgnoreCase(b);
    }

    @Override
    public boolean cancel(String taskId) {
        TaskState task = tasks.get(taskId);
        if (task == null) {
            return false;
        }
        synchronized (task) {
            if (isFinished(task.status)) {
                return false;
            }
            task.cancelled = true;
            if (DownloadTaskStatusEnum.PENDING.equals(task.status)) {
                task.status = DownloadTaskStatusEnum.CANCELLED;
                task.speed = 0;
                persist(task);
            }
            publish(task);
        }
        return true;
    }

    @Override
    public DownloadDeleteResult delete(String taskId, String chosenPath, boolean removeRecord) {
        if (StringUtils.isBlank(taskId)) {
            throw new IllegalArgumentException("任务 ID 不能为空");
        }
        DownloadRecord record = downloadTaskRepository.findById(taskId);
        TaskState active = tasks.get(taskId);
        if (record == null && active == null) {
            throw new IllegalArgumentException("下载任务不存在：" + taskId);
        }
        // 进行中的任务不允许删除文件，必须先取消，避免删除正在写入的半成品
        DownloadTaskStatusEnum status = active != null ? active.status : record.getStatus();
        if (!isFinished(status)) {
            throw new IllegalStateException("任务仍在进行中，请先取消再删除");
        }

        // 组装定位查询：优先用内存（含刚写入的 mtime），其次用库中记录
        DownloadLocateQuery query = toLocateQuery(record, active);
        FileLocateCandidate target = null;

        if (StringUtils.isNotBlank(chosenPath)) {
            // 用户已在候选列表中确认，直接按该路径构造候选并再做一次安全校验
            target = FileLocateCandidate.builder()
                    .path(chosenPath)
                    .fileName(java.nio.file.Paths.get(chosenPath).getFileName().toString())
                    .reason(FileLocateCandidate.MatchReason.RECORDED_PATH)
                    .confident(true)
                    .build();
            if (!isSafeCandidate(query, chosenPath)) {
                return DownloadDeleteResult.builder()
                        .deleted(false)
                        .message("所选路径不在下载目录内，已拒绝删除")
                        .build();
            }
        } else {
            List<FileLocateCandidate> candidates = fileLocator.locate(query);
            if (candidates.isEmpty()) {
                // 文件已不存在：按用户选择处理记录，返回「未删除」但可清理记录
                if (removeRecord) {
                    removeTask(taskId, active);
                } else {
                    downloadTaskRepository.clearFile(taskId);
                    if (active != null) {
                        synchronized (active) {
                            active.filePath = null;
                            active.fileLastModified = 0;
                        }
                        publish(active);
                    }
                }
                return DownloadDeleteResult.builder()
                        .deleted(false)
                        .message("文件已不存在，已同步任务记录")
                        .build();
            }
            if (candidates.size() > 1) {
                // 多个候选（同名文件并存 / 指纹撞上分段包）：交用户确认，不自动删除
                return DownloadDeleteResult.builder()
                        .deleted(false)
                        .needChoose(true)
                        .candidates(candidates)
                        .message("找到多个可能匹配的文件，请选择要删除的项")
                        .build();
            }
            target = candidates.get(0);
        }

        DownloadSourceEnum source = sourceOf(record, active);
        IDownloadedFileDeleter deleter = deleterFactory.get(source);
        DownloadDeleteResult result = deleter.delete(DownloadDeleteContext.builder()
                .taskId(taskId)
                .source(source)
                .sourceId(query.getSourceId())
                .saveDir(query.getSaveDir())
                .title(titleOf(record, active))
                .candidate(target)
                .build());

        if (!result.isDeleted()) {
            // 删除失败时保留记录，避免出现「记录没了文件还在」
            return result;
        }
        if (removeRecord) {
            removeTask(taskId, active);
        } else {
            downloadTaskRepository.clearFile(taskId);
            if (active != null) {
                synchronized (active) {
                    active.filePath = null;
                    active.fileLastModified = 0;
                }
                publish(active);
            }
        }
        return result;
    }

    @Override
    public void remove(String taskId) {
        if (StringUtils.isBlank(taskId)) {
            throw new IllegalArgumentException("任务 ID 不能为空");
        }
        DownloadRecord record = downloadTaskRepository.findById(taskId);
        TaskState active = tasks.get(taskId);
        if (record == null && active == null) {
            throw new IllegalArgumentException("下载任务不存在：" + taskId);
        }
        // 进行中的任务不允许直接移除记录，避免丢失仍在写的任务
        DownloadTaskStatusEnum status = active != null ? active.status : record.getStatus();
        if (!isFinished(status)) {
            throw new IllegalStateException("任务仍在进行中，请先取消再移除记录");
        }
        removeTask(taskId, active);
    }

    /** 移除任务：内存表与数据库同时清理 */
    private void removeTask(String taskId, TaskState active) {
        tasks.remove(taskId);
        downloadTaskRepository.delete(taskId);
    }

    @Override
    public String retry(String taskId) {
        if (StringUtils.isBlank(taskId)) {
            throw new IllegalArgumentException("任务 ID 不能为空");
        }
        DownloadRecord record = downloadTaskRepository.findById(taskId);
        TaskState active = tasks.get(taskId);
        if (record == null && active == null) {
            throw new IllegalArgumentException("下载任务不存在：" + taskId);
        }
        // 只有失败 / 已取消可以重试；进行中重复点击会得到两条并行任务，已完成则无需重试
        DownloadTaskStatusEnum status = active != null ? active.status : record.getStatus();
        if (isFinished(status) && !DownloadTaskStatusEnum.FAILED.equals(status)
                && !DownloadTaskStatusEnum.CANCELLED.equals(status)) {
            throw new IllegalStateException("只有失败或已取消的任务可以重试");
        }
        if (!isFinished(status)) {
            throw new IllegalStateException("任务仍在进行中，无需重试");
        }

        DownloadRequest request = DownloadRequest.builder()
                .source(sourceOf(record, active))
                .sourceId(sourceIdOf(record, active))
                .title(titleOf(record, active))
                .fileUrl(fileUrlOf(record, active))
                .fileName(filenameOf(record, active))
                .saveDir(saveDirOf(record, active))
                .expectedSize(expectedSizeOf(record, active))
                .cleanupPattern(cleanupPatternOf(record, active))
                .build();
        // 旧记录先可下载地址校验：地址丢了再建任务只会立刻再失败一次
        if (!isAcceptable(request)) {
            throw new IllegalStateException("原下载地址已失效，无法重试");
        }

        String newTaskId = submit(request);
        // 新任务已入队，旧失败记录不再有意义，避免同一资源在列表里堆两条
        removeTask(taskId, active);
        return newTaskId;
    }

    private String sourceIdOf(DownloadRecord record, TaskState active) {
        return active != null ? active.sourceId : record.getSourceId();
    }

    private String fileUrlOf(DownloadRecord record, TaskState active) {
        return active != null ? active.fileUrl : record.getFileUrl();
    }

    private String filenameOf(DownloadRecord record, TaskState active) {
        return active != null ? active.filename : record.getFilename();
    }

    private String saveDirOf(DownloadRecord record, TaskState active) {
        return active != null ? active.saveDir : record.getSaveDir();
    }

    private long expectedSizeOf(DownloadRecord record, TaskState active) {
        if (active != null) {
            return active.expectedSize;
        }
        return record.getExpectedSize() == null ? 0L : record.getExpectedSize();
    }

    private String cleanupPatternOf(DownloadRecord record, TaskState active) {
        return active != null ? active.cleanupPattern : record.getCleanupPattern();
    }

    private DownloadSourceEnum sourceOf(DownloadRecord record, TaskState active) {
        if (active != null) {
            return active.source;
        }
        return record.getSource() == null ? DownloadSourceEnum.OTHER : record.getSource();
    }

    private String titleOf(DownloadRecord record, TaskState active) {
        return active != null ? active.title : record.getTitle();
    }

    /** 组装定位查询；内存任务优先，保证刚下载完成的 mtime 可用 */
    private DownloadLocateQuery toLocateQuery(DownloadRecord record, TaskState active) {
        if (active != null) {
            synchronized (active) {
                return DownloadLocateQuery.builder()
                        .taskId(active.id)
                        .saveDir(active.saveDir)
                        .filename(active.filename)
                        .filePath(active.filePath)
                        .sizeBytes(active.totalBytes > 0 ? active.totalBytes : active.downloadedBytes)
                        .lastModified(active.fileLastModified)
                        .sourceId(active.sourceId)
                        .build();
            }
        }
        return DownloadLocateQuery.builder()
                .taskId(record.getId())
                .saveDir(record.getSaveDir())
                .filename(record.getFilename())
                .filePath(record.getFilePath())
                .sizeBytes(record.getTotalBytes() == null ? 0L : record.getTotalBytes())
                .lastModified(record.getFileLastModified() == null ? 0L : record.getFileLastModified())
                .sourceId(record.getSourceId())
                .build();
    }

    /** 再次校验用户选定的路径：必须位于 saveDir 之下的普通文件 */
    private boolean isSafeCandidate(DownloadLocateQuery query, String path) {
        try {
            Path root = Paths.get(query.getSaveDir()).toAbsolutePath().normalize();
            Path candidate = Paths.get(path).toAbsolutePath().normalize();
            return candidate.startsWith(root) && !candidate.equals(root) && Files.isRegularFile(candidate);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public int clearFinished() {
        int removed = 0;
        for (Map.Entry<String, TaskState> entry : tasks.entrySet()) {
            TaskState task = entry.getValue();
            synchronized (task) {
                if (!isFinished(task.status)) {
                    continue;
                }
            }
            tasks.remove(entry.getKey());
            removed++;
        }
        int deleted = downloadTaskRepository.deleteFinished();
        return Math.max(removed, deleted);
    }

    /** 下载主流程：先写临时文件，成功后清理同资源旧文件并移动到目标目录 */
    private void run(TaskState task) {
        if (task.cancelled) {
            return;
        }
        Path part = null;
        try {
            Path tempDir = DataDirs.dataRoot().resolve("download-temp");
            Files.createDirectories(tempDir);
            part = tempDir.resolve(task.id + FileTypeConstants.part());

            long downloaded = 0L;
            try (HttpStreamResponse response = httpStreamClient.get(
                    task.fileUrl, task.preferredIp, null, 30 * 60)) {
                if (response.statusCode() != 200) {
                    throw new HttpStatusException(response.statusCode());
                }

                long contentLength = response.contentLength();
                // 服务器没给 Content-Length 时退回来源声明的大小，二者都为 0 时进度只能显示 0
                synchronized (task) {
                    if (contentLength > 0) {
                        task.totalBytes = contentLength;
                    } else if (task.totalBytes <= 0) {
                        task.totalBytes = task.expectedSize;
                    }
                    task.status = DownloadTaskStatusEnum.DOWNLOADING;
                }
                publish(task);

                long lastEmit = System.nanoTime();
                long lastBytes = 0L;
                byte[] buffer = new byte[64 * 1024];

                try (InputStream input = response.body();
                     OutputStream output = Files.newOutputStream(part,
                             StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        if (task.cancelled) {
                            throw new DownloadCancelledException();
                        }
                        output.write(buffer, 0, read);
                        downloaded += read;
                        long now = System.nanoTime();
                        // 每 200ms 才发布一次进度，避免小分块高频写 SSE
                        if (now - lastEmit >= PROGRESS_INTERVAL_NANOS) {
                            double seconds = (now - lastEmit) / 1_000_000_000.0;
                            long speed = seconds > 0 ? Math.round((downloaded - lastBytes) / seconds) : 0L;
                            synchronized (task) {
                                task.downloadedBytes = downloaded;
                                task.speed = speed;
                                task.progress = percent(downloaded, task.totalBytes);
                            }
                            publish(task);
                            lastEmit = now;
                            lastBytes = downloaded;
                        }
                    }
                }
            }

            Path targetDir = Paths.get(task.saveDir);
            Files.createDirectories(targetDir);
            Path target = targetDir.resolve(task.filename);
            cleanupSameSource(task.saveDir, task.cleanupPattern, target);
            moveIntoPlace(part, target);
            part = null;
            // 记录落盘后的 mtime：文件被改名后仍能靠「大小 + 时间」指纹认回
            long lastModified;
            try {
                lastModified = Files.getLastModifiedTime(target).toMillis();
            } catch (IOException e) {
                lastModified = System.currentTimeMillis();
            }

            synchronized (task) {
                task.downloadedBytes = downloaded;
                task.totalBytes = downloaded;
                task.progress = 100;
                task.speed = 0L;
                task.status = DownloadTaskStatusEnum.COMPLETED;
                task.filePath = target.toString();
                task.fileLastModified = lastModified;
            }
            persist(task);
            publish(task);
            workshopMetaService.saveFromDownloadAsync(task.source, task.sourceId, task.title,
                    task.fileUrl, target);
            log.info("下载完成: {} -> {}", task.fileUrl, target);
        } catch (DownloadCancelledException e) {
            deleteQuietly(part);
            synchronized (task) {
                task.status = DownloadTaskStatusEnum.CANCELLED;
                task.speed = 0L;
            }
            persist(task);
            publish(task);
        } catch (Exception e) {
            deleteQuietly(part);
            // 不做自动重试：任何异常（超时、5xx、磁盘错误）都直接置为失败，由用户重新发起
            log.warn("下载失败: {} ({})", task.fileUrl, task.title, e);
            fail(task, friendlyError(e));
        }
    }

    /**
     * 移动到最终位置：优先原子移动，跨盘时退化为复制后删除。
     */
    private void moveIntoPlace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(source);
        }
    }

    /** 按通配符清理同目录下同一来源的旧文件，保证同一资源只保留一份 */
    private void cleanupSameSource(String saveDir, String pattern, Path keep) {
        if (StringUtils.isBlank(pattern)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(Paths.get(saveDir), pattern)) {
            for (Path path : stream) {
                if (Files.isRegularFile(path) && !path.equals(keep)) {
                    Files.deleteIfExists(path);
                }
            }
        } catch (Exception e) {
            log.warn("清理同来源旧文件失败: {}", pattern, e);
        }
    }

    private void fail(TaskState task, String message) {
        synchronized (task) {
            task.status = DownloadTaskStatusEnum.FAILED;
            task.error = message;
            task.speed = 0L;
        }
        persist(task);
        publish(task);
    }

    /**
     * 把底层异常转成用户能判断「要不要重试」的中文说明。
     *
     * <p>分三类：网络可重试（断流、超时、连接失败）、资源不可用（4xx）、本地写入失败（磁盘）。
     * 未知异常保留原始信息兜底，避免吞掉线索。
     */
    private String friendlyError(Exception e) {
        if (e instanceof java.net.SocketTimeoutException) {
            return "下载超时，网络较慢时可重试";
        }
        if (e instanceof java.net.UnknownHostException) {
            return "无法解析下载地址的域名，请检查网络或代理设置";
        }
        if (e instanceof java.net.ConnectException) {
            return "连接下载服务器失败，请检查网络后重试";
        }
        if (e instanceof javax.net.ssl.SSLException) {
            return "HTTPS 证书校验失败，可能是代理或网络环境拦截";
        }
        if (e instanceof HttpStatusException httpError) {
            return httpError.toFriendlyMessage();
        }
        if (e instanceof java.nio.file.FileSystemException) {
            return "写入文件失败，请检查磁盘空间或目录权限";
        }
        if (e instanceof IOException) {
            return "下载连接被中断（" + describe(e) + "），可重试";
        }
        return "下载失败：" + describe(e);
    }

    /** 异常描述：优先 message，取不到时退化为异常类型名 */
    private String describe(Exception e) {
        String message = e.getMessage();
        return StringUtils.isBlank(message) ? e.getClass().getSimpleName() : message.trim();
    }

    /** HTTP 非 200：按状态码给出可执行的建议 */
    private static class HttpStatusException extends IOException {

        private final int statusCode;

        HttpStatusException(int statusCode) {
            super("下载服务器返回 HTTP " + statusCode);
            this.statusCode = statusCode;
        }

        String toFriendlyMessage() {
            if (statusCode == 403 || statusCode == 401) {
                return "下载链接已失效或无权限（HTTP " + statusCode + "），重试通常无效";
            }
            if (statusCode == 404 || statusCode == 410) {
                return "文件已从服务器移除（HTTP " + statusCode + "），重试通常无效";
            }
            if (statusCode == 429) {
                return "请求过于频繁被限流（HTTP 429），稍后重试";
            }
            if (statusCode >= 500) {
                return "下载服务器暂时不可用（HTTP " + statusCode + "），稍后重试";
            }
            return "下载服务器返回 HTTP " + statusCode;
        }
    }

    private void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("删除临时文件失败: {}", path, e);
        }
    }

    private void publish(TaskState task) {
        eventPublisher.publish(toTask(task));
    }

    /** 写库失败只记日志，不影响下载主流程 */
    private void persist(TaskState task) {
        try {
            downloadTaskRepository.save(toRecord(task));
        } catch (Exception e) {
            log.warn("下载任务状态写库失败: {}", task.id, e);
        }
    }

    private DownloadTask toTask(TaskState task) {
        synchronized (task) {
            return DownloadTask.builder()
                    .id(task.id)
                    .source(task.source)
                    .sourceId(task.sourceId)
                    .title(task.title)
                    .filename(task.filename)
                    .filePath(task.filePath)
                    .fileDeleted(StringUtils.isBlank(task.filePath) && task.hasCompleted())
                    .status(task.status)
                    .progress(task.progress)
                    .totalBytes(task.totalBytes)
                    .downloadedBytes(task.downloadedBytes)
                    .speedBytesPerSec(task.speed)
                    .error(task.error)
                    .createdAt(task.createdAt)
                    .createdAtMillis(task.createdAtMillis)
                    .updatedAtMillis(task.createdAtMillis)
                    .build();
        }
    }

    private DownloadRecord toRecord(TaskState task) {
        synchronized (task) {
            return DownloadRecord.builder()
                    .id(task.id)
                    .source(task.source)
                    .sourceId(task.sourceId)
                    .title(task.title)
                    .fileUrl(task.fileUrl)
                    .filename(task.filename)
                    .saveDir(task.saveDir)
                    .filePath(task.filePath)
                    .fileLastModified(task.fileLastModified <= 0 ? null : task.fileLastModified)
                    .expectedSize(task.expectedSize)
                    .cleanupPattern(task.cleanupPattern)
                    .status(task.status)
                    .progress(task.progress)
                    .totalBytes(task.totalBytes)
                    .downloadedBytes(task.downloadedBytes)
                    .speedBytesPerSec(task.speed)
                    .error(task.error)
                    .createdAtMillis(task.createdAtMillis)
                    .createdAt(task.createdAt)
                    .build();
        }
    }

    private DownloadTask toTask(DownloadRecord record) {
        return DownloadTask.builder()
                .id(record.getId())
                .source(record.getSource())
                .sourceId(record.getSourceId())
                .title(record.getTitle())
                .filename(record.getFilename())
                .filePath(record.getFilePath())
                .fileDeleted(DownloadTaskStatusEnum.COMPLETED.equals(record.getStatus())
                        && StringUtils.isBlank(record.getFilePath()))
                .status(record.getStatus())
                .progress(record.getProgress() == null ? 0 : record.getProgress())
                .totalBytes(record.getTotalBytes() == null ? 0L : record.getTotalBytes())
                .downloadedBytes(record.getDownloadedBytes() == null ? 0L : record.getDownloadedBytes())
                .speedBytesPerSec(record.getSpeedBytesPerSec() == null ? 0L : record.getSpeedBytesPerSec())
                .error(record.getError())
                .createdAt(record.getCreatedAt())
                .createdAtMillis(record.getCreatedAtMillis())
                .updatedAtMillis(record.getUpdatedAtMillis())
                .build();
    }

    private static boolean isFinished(DownloadTaskStatusEnum status) {
        return DownloadTaskStatusEnum.COMPLETED.equals(status)
                || DownloadTaskStatusEnum.FAILED.equals(status)
                || DownloadTaskStatusEnum.CANCELLED.equals(status);
    }

    private static int percent(long downloaded, long total) {
        if (total <= 0) {
            return 0;
        }
        // 下载中最多显示 99，100 只在文件落到最终位置后设置
        return (int) Math.min(99, downloaded * 100 / total);
    }

    /**
     * 文件名规则：优先使用调用方给出的名字（保留扩展名），为空则用来源标识拼扩展名；
     * 扩展名只接受 1~8 位字母数字，非法时回退 .bin。
     */
    private String buildFilename(String sourceId, String originalName) {
        String ext = StrConstants.DOT + "bin";
        String base = sourceId;
        if (StringUtils.isNotBlank(originalName)) {
            String name = originalName.trim();
            int index = name.lastIndexOf(StrConstants.DOT);
            if (index > 0) {
                String candidate = name.substring(index);
                if (candidate.matches("\\.[A-Za-z0-9]{1,8}")) {
                    ext = candidate.toLowerCase();
                    base = name.substring(0, index);
                } else {
                    base = name;
                }
            } else {
                base = name;
            }
        }
        String safe = base.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return StringUtils.isBlank(safe) ? sourceId + ext : safe + ext;
    }

    private static class TaskState {
        private String id;
        private DownloadSourceEnum source;
        private String sourceId;
        private String title;
        private String fileUrl;
        private String filename;
        /** 创建任务时解析到的 Steam CDN 优选 IP；空表示直连 */
        private String preferredIp;
        private long expectedSize;
        private String saveDir;
        private String cleanupPattern;
        private long createdAtMillis;
        private String createdAt;
        private String filePath;
        private long fileLastModified;
        private DownloadTaskStatusEnum status = DownloadTaskStatusEnum.PENDING;
        private int progress;
        private long totalBytes;
        private long downloadedBytes;
        private long speed;
        private String error;
        private volatile boolean cancelled;

        /** 任务是否完成过（刷新后 filePath 为空即表示文件已被删除，而不是从未下载） */
        boolean hasCompleted() {
            return DownloadTaskStatusEnum.COMPLETED.equals(status);
        }
    }

    private static class DownloadCancelledException extends RuntimeException {
    }
}
