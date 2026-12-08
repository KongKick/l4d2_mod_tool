package net.kick.bis.trigger.http;

/*
 * 文件职责：下载管理的 HTTP 接口：任务列表、取消、清理终态任务与 SSE 进度推送。
 * 所属层：trigger / 接口层，只做参数校验与 SSE 传输，映射交给 DownloadDtoConverter。
 * 关键依赖：domain.download 的 IDownloadService（公共下载队列）与 DownloadEventHub（SSE 事件总线）。
 * 数据流：任意来源把文件交给 IDownloadService 后，这里负责把任务状态以轮询 + SSE 两种方式暴露给前端。
 */

import net.kick.bis.api.dto.DownloadDeleteRequestDTO;
import net.kick.bis.api.dto.DownloadDeleteResultDTO;
import net.kick.bis.api.dto.DownloadTaskDTO;
import net.kick.bis.api.dto.DownloadTaskDetailDTO;
import net.kick.bis.api.dto.DownloadTaskIdRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.domain.download.service.DownloadEventHub;
import net.kick.bis.domain.download.service.IDownloadService;
import net.kick.bis.domain.download.service.IDownloadTaskDetailService;
import net.kick.bis.trigger.http.converter.DownloadDtoConverter;
import net.kick.bis.types.enums.DownloadSortEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 下载管理：任务查询、取消、清理与 SSE 进度。
 *
 * <p>这是公共模块接口，工坊、直链等任何下载来源共用同一份任务列表。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：本类无状态；任务状态在 DownloadService 的 ConcurrentHashMap 中，
 * SSE 订阅者在 DownloadEventHub 的 CopyOnWriteArrayList 中。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/downloads")
public class DownloadController {

    @Autowired
    private IDownloadService downloadService;

    @Autowired
    private DownloadEventHub eventHub;

    @Autowired
    private DownloadDtoConverter dtoConverter;

    @Autowired
    private IDownloadTaskDetailService downloadTaskDetailService;

    /**
     * 查询全部下载任务；默认按创建时间倒序。
     *
     * @param sort 排序字段：filename / title / createdAt / updatedAt；缺省按创建时间
     * @param asc  是否正序；缺省为倒序（最新任务在前）
     * @return 任务快照；读取失败由全局异常处理器转换
     * 副作用：读内存任务表与 download_task 表，不触发网络
     */
    @GetMapping
    public Response<List<DownloadTaskDTO>> tasks(
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "asc", required = false) Boolean asc) {
        return Response.success(dtoConverter.toTaskDTOList(
                downloadService.snapshot(DownloadSortEnum.fromValue(sort), asc != null && asc)));
    }

    /**
     * 下载任务详情：任务快照 + 本地文件信息 + Mod 元数据 + 工坊信息。
     *
     * <p>元数据优先复用 mod_meta 缓存，缺失时现场解析 VPK；工坊来源会额外查询一次工坊详情
     * 补预览图与标签，该查询失败只降级，不影响本地信息返回。
     *
     * @param id 任务 ID
     * @return 详情；ID 为空返回 0002，任务不存在由全局处理器转 0002
     * 异常：IllegalArgumentException 转 0002
     * 副作用：只读 download_task / mod_meta 表与磁盘 VPK；工坊来源时发起 HTTP 请求
     */
    @GetMapping("/detail")
    public Response<DownloadTaskDetailDTO> detail(@RequestParam("id") String id) {
        if (StringUtils.isBlank(id)) {
            return Response.error("0002", "任务 ID 不能为空");
        }
        return Response.success(dtoConverter.toDetailDTO(downloadTaskDetailService.detail(id)));
    }

    /**
     * 取消下载任务：排队中直接置为已取消，下载中由下载线程在下一个缓冲区周期中止。
     *
     * @param requestDTO 含 taskId
     * @return 是否成功标记取消；任务不存在或已结束时返回 false
     * 异常：由全局异常处理器统一转换
     * 副作用：修改任务状态并推送 SSE；已完成的文件不会被删除
     */
    @PostMapping("/cancel")
    public Response<Boolean> cancel(@RequestBody DownloadTaskIdRequestDTO requestDTO) {
        String taskId = requestDTO == null ? null : requestDTO.getTaskId();
        if (StringUtils.isBlank(taskId)) {
            return Response.error("0002", "任务 ID 为空");
        }
        return Response.success(downloadService.cancel(taskId));
    }

    /**
     * 清理终态任务（已完成 / 失败 / 已取消）。
     *
     * @return 清理条数；运行中的任务不受影响
     * 副作用：从内存移除终态任务，并逻辑删除 download_task 表中对应行
     */
    @PostMapping("/clear-finished")
    public Response<Integer> clearFinished() {
        return Response.success(downloadService.clearFinished());
    }

    /**
     * 删除任务对应的磁盘文件。
     *
     * <p>命中唯一可信文件时直接删除；命中多个候选时返回 needChoose=true 与候选列表，由用户选择后带 path 再请求一次。
     * 删除动作按来源分派：工坊移入回收站（可恢复），直链直接删除。
     *
     * @param requestDTO 含 taskId（必填）、path（候选路径，可空）、removeRecord（是否同时删除任务记录）
     * @return 删除结果；taskId 为空返回 0002；任务进行中或不存在由全局处理器转 0002
     * 异常：IllegalArgumentException / IllegalStateException 转 0002
     * 副作用：移动或删除磁盘文件；removeRecord=true 时删除 download_task 行
     */
    @PostMapping("/delete")
    public Response<DownloadDeleteResultDTO> delete(@RequestBody DownloadDeleteRequestDTO requestDTO) {
        if (requestDTO == null || StringUtils.isBlank(requestDTO.getTaskId())) {
            return Response.error("0002", "任务 ID 不能为空");
        }
        DownloadDeleteResult result = downloadService.delete(
                requestDTO.getTaskId(), requestDTO.getPath(), requestDTO.isRemoveRecord());
        return Response.success(dtoConverter.toDeleteResultDTO(result));
    }

    /**
     * 只移除任务记录，不触碰磁盘文件。
     *
     * <p>用于「文件已删除」或失败 / 已取消的任务：这些任务没有可删的文件，用户只需要清掉记录。
     * 想同时删文件请用 /delete（带 removeRecord=true）。
     *
     * @param requestDTO 含 taskId
     * @return 固定 true；taskId 为空返回 0002，任务不存在或进行中由全局处理器转 0002
     * 副作用：逻辑删除 download_task 表行并移出内存任务表
     */
    @PostMapping("/remove")
    public Response<Boolean> remove(@RequestBody DownloadTaskIdRequestDTO requestDTO) {
        String taskId = requestDTO == null ? null : requestDTO.getTaskId();
        if (StringUtils.isBlank(taskId)) {
            return Response.error("0002", "任务 ID 不能为空");
        }
        downloadService.remove(taskId);
        return Response.success(true);
    }

    /**
     * 重试失败 / 已取消的任务。
     *
     * <p>不续传：按原下载地址新建一个任务从 0 开始，旧记录随即移除，列表里不会留下两条同资源任务。
     *
     * @param requestDTO 含 taskId
     * @return 新任务 ID；taskId 为空返回 0002
     * 异常：任务不存在、状态不允许重试、原地址失效由全局处理器转 0002
     * 副作用：提交后台下载；逻辑删除旧任务记录
     */
    @PostMapping("/retry")
    public Response<String> retry(@RequestBody DownloadTaskIdRequestDTO requestDTO) {
        String taskId = requestDTO == null ? null : requestDTO.getTaskId();
        if (StringUtils.isBlank(taskId)) {
            return Response.error("0002", "任务 ID 不能为空");
        }
        return Response.success(downloadService.retry(taskId));
    }

    /**
     * SSE 订阅下载进度：连接建立后先收到 ready 事件，之后是 task 事件与 15 秒一次心跳注释。
     *
     * @return 由 DownloadEventHub 管理的长连接（0 表示永不超时）
     * 副作用：向事件总线注册订阅者，连接关闭/异常时自动移除
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return eventHub.subscribe();
    }
}
