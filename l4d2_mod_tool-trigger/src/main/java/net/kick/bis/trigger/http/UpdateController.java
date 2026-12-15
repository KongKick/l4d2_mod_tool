package net.kick.bis.trigger.http;

/*
 * 文件职责：版本检查与安装包下载接口：读取检查结果、触发检查、应用内下载安装包、读取进度与取消。
 * 所属层：trigger / 接口层，只做参数校验与结果映射。
 * 关键依赖：domain.update 的 IUpdateService、UpdateEventHub、UpdateDtoConverter。
 * 数据流：启动子线程 → UpdateService.check() 写缓存 → 前端 GET /check 读取；按钮触发时 POST /refresh；
 *         POST /download 由后端下载安装包，进度通过 /stream 的 SSE 推送。
 */

import net.kick.bis.api.dto.UpdateCheckResultDTO;
import net.kick.bis.api.dto.UpdateDownloadRequestDTO;
import net.kick.bis.api.dto.UpdateMirrorDTO;
import net.kick.bis.api.dto.UpdateProgressDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.model.valobj.UpdateProgress;
import net.kick.bis.domain.update.service.IUpdateService;
import net.kick.bis.domain.update.service.UpdateEventHub;
import net.kick.bis.trigger.http.converter.UpdateDtoConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 版本检查与更新下载接口。
 *
 * <p>检查与下载都由后端发起，避免前端直连 GitCode/GitHub 受 WebView 网络策略影响；
 * 下载前可读取并测速下载源，安装包请求由后端按源类型解析；
 * 接口只返回版本号与下载进度，是否「比自己新」由前端比较。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：无本地状态；检查并发由 UpdateService 内部 CAS 串行化，下载线程唯一。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/update")
public class UpdateController {

    @Autowired
    private IUpdateService updateService;

    @Autowired
    private UpdateEventHub eventHub;

    @Autowired
    private UpdateDtoConverter dtoConverter;

    /**
     * 读取最近一次检查结果（不发起网络请求）。
     *
     * @return 检查结果；后端刚启动、子线程尚未完成时 state 为 pending
     * 副作用：无
     */
    @GetMapping("/check")
    public Response<UpdateCheckResultDTO> getCheckResult() {
        return Response.success(dtoConverter.toResultDTO(updateService.current()));
    }

    /**
     * 读取可用的安装包下载源（GitCode 国内、GitHub 直连 + 固定镜像），不做测速。
     *
     * <p>前端打开更新弹窗时先拿列表占位，再调用 {@link #probeMirrors()} 填延迟。
     *
     * @return 下载源列表，latencyMs 均为 0
     * 副作用：无
     */
    @GetMapping("/mirrors")
    public Response<List<UpdateMirrorDTO>> getMirrors() {
        return Response.success(dtoConverter.toMirrorDTOList(updateService.mirrors()));
    }

    /**
     * 对全部下载源并行测速，返回每一个源的延迟。
     *
     * <p>同步等待所有探测完成，单个源最多约 6 秒（HEAD 超时后再 GET）；
     * 全部超时也不会抛异常，latencyMs 为 -1。
     *
     * @return 与 {@link #getMirrors()} 顺序一致的测速结果
     * 副作用：对每个下载源发起 HEAD/GET 请求
     */
    @PostMapping("/mirrors/probe")
    public Response<List<UpdateMirrorDTO>> probeMirrors() {
        return Response.success(dtoConverter.toMirrorDTOList(updateService.probeMirrors()));
    }

    /**
     * 立即触发一次检查（用户点击刷新按钮时调用）。
     *
     * <p>同步等待结果，最长约 8 秒（内部请求超时）；超时不会抛异常，返回 error 状态。
     *
     * @return 本次检查结果
     * 副作用：发起一次 HTTPS 请求并更新内存缓存
     */
    @PostMapping("/refresh")
    public Response<UpdateCheckResultDTO> refresh() {
        UpdateCheckResult result = updateService.check();
        return Response.success(dtoConverter.toResultDTO(result));
    }

    /**
     * 开始下载最新版本安装包（应用内下载，不打开浏览器）。
     *
     * <p>已在下载中时直接返回当前进度；没有安装包直链时返回 failed 阶段，由前端提示手动下载。
     *
     * @param request 下载源选择；null 或 mirror 为空表示自动选择当前主源
     * @return 初始下载进度
     * 副作用：写数据目录 updates 文件夹；后台线程下载并广播 SSE 进度
     */
    @PostMapping("/download")
    public Response<UpdateProgressDTO> download(
            @RequestBody(required = false) UpdateDownloadRequestDTO request) {
        String mirror = request == null ? null : request.getMirror();
        UpdateProgress progress = updateService.startDownload(mirror);
        return Response.success(dtoConverter.toProgressDTO(progress));
    }

    /**
     * 读取安装包下载进度（不发起网络请求）。
     *
     * @return 当前进度；从未下载过时 stage 为 idle
     * 副作用：无
     */
    @GetMapping("/download")
    public Response<UpdateProgressDTO> downloadProgress() {
        return Response.success(dtoConverter.toProgressDTO(updateService.progress()));
    }

    /**
     * 取消正在进行的安装包下载。
     *
     * @return 是否确实取消了进行中的任务
     * 副作用：置取消标记；下载线程在下一个缓冲区周期中止并删除临时文件
     */
    @PostMapping("/download/cancel")
    public Response<Boolean> cancelDownload() {
        return Response.success(updateService.cancelDownload());
    }

    /**
     * SSE 订阅安装包下载进度：连接建立后先收到 ready 事件，之后是 progress 事件。
     *
     * @return 由 UpdateEventHub 管理的长连接（0 表示永不超时）
     * 副作用：向事件总线注册订阅者，连接关闭/异常时自动移除
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return eventHub.subscribe();
    }
}
