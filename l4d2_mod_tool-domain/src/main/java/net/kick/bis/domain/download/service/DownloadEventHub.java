package net.kick.bis.domain.download.service;

/*
 * 文件职责：下载进度的 SSE 事件总线，维护订阅者集合并向所有前端连接广播任务快照。
 * 所属领域：download（公共下载管理模块），实现 IDownloadEventPublisher；
 *          被 trigger 层 DownloadController（订阅）与 DownloadService（发布）使用。
 * 关键依赖：Spring SseEmitter、Jackson（DownloadTask 序列化）、单线程定时器（心跳）。
 * 数据流：subscribe 注册 emitter → publish 广播 task 事件；每 15 秒发送一次注释帧保活。
 */

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.download.adapter.port.IDownloadEventPublisher;
import net.kick.bis.domain.download.model.valobj.DownloadTask;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 下载进度的事件总线：用 SSE 把任务状态推给前端。
 * 本地单机工具，订阅者通常只有当前窗口一个，保持实现简单。
 *
 * <p>生命周期：Spring 单例（@Component）；构造后启动一个守护线程做心跳，进程退出前不会关闭。
 * 线程安全：订阅者列表用 CopyOnWriteArrayList，可并发遍历/增删；发送失败时直接移除订阅者。
 *
 * <p>持有的可变状态：{@link #emitters}（当前 SSE 连接）；心跳线程为常驻守护线程。
 */
@Slf4j
@Component
public class DownloadEventHub implements IDownloadEventPublisher {

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    @Autowired
    private ObjectMapper objectMapper;

    /** 启动心跳线程：定期发注释帧，避免前端 EventSource 或中间层因长时间无数据而断开 */
    @PostConstruct
    public void startHeartbeat() {
        ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "download-sse-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        heartbeat.scheduleAtFixedRate(this::heartbeat, 15, 15, TimeUnit.SECONDS);
    }

    /**
     * 订阅进度事件。
     *
     * @return 永不超时的 SseEmitter（0L）；连接完成/超时/异常时自动从订阅者列表移除
     * 副作用：向订阅者列表新增连接，并立即发送 ready 事件；发送失败会立刻移除该连接
     */
    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);
        Runnable remove = () -> emitters.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());
        try {
            emitter.send(SseEmitter.event().name("ready").data("ok"));
        } catch (Exception e) {
            remove.run();
        }
        return emitter;
    }

    // TODO(重构): 订阅者用 0L（永不超时）且无数量上限，只有发送抛异常时才移除；客户端静默断网等场景可能长期占用连接与线程，建议设置超时/上限，并在心跳中做存活检测。
    /**
     * 向所有订阅者广播一条任务状态。
     *
     * @param task 任务快照；直接序列化领域模型（字段与前端契约一致），为 null 时忽略
     * 副作用：写多个 SSE 连接；序列化失败只记日志，发送失败的连接会被移除
     */
    @Override
    public void publish(DownloadTask task) {
        if (task == null) {
            return;
        }
        String payload;
        try {
            payload = objectMapper.writeValueAsString(task);
        } catch (Exception e) {
            log.warn("下载任务序列化失败: {}", task.getId(), e);
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("task").data(payload));
            } catch (Exception e) {
                emitters.remove(emitter);
            }
        }
    }

    private void heartbeat() {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("ping"));
            } catch (Exception e) {
                emitters.remove(emitter);
            }
        }
    }
}
