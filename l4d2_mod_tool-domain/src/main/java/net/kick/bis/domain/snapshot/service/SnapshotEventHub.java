package net.kick.bis.domain.snapshot.service;

/*
 * 文件职责：快照进度的 SSE 事件总线，维护订阅者集合并向所有前端连接广播进度快照。
 * 所属层：domain 层 snapshot 子模块的服务，实现 ISnapshotEventPublisher；
 *         被 SnapshotController（订阅）与 SnapshotService（发布）使用。
 * 关键依赖：Spring SseEmitter、Jackson（SnapshotProgress 序列化）。
 * 数据流：subscribe 注册 emitter → publish 广播 progress 事件；连接异常时自动移除订阅者。
 */

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotProgress;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 快照进度的事件总线。
 *
 * <p>本地单机工具，订阅者通常只有当前窗口一个，因此不引入额外线程池或队列。
 * 进度事件由创建线程同步发送，发送失败只移除该连接，不影响快照创建本身。
 *
 * <p>生命周期：Spring 单例（@Component），随应用启动创建。
 * 线程安全：订阅者列表用 CopyOnWriteArrayList，可并发遍历/增删。
 *
 * <p>持有的可变状态：{@link #emitters}（当前 SSE 连接）。
 */
@Slf4j
@Component
public class SnapshotEventHub implements ISnapshotEventPublisher {

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    @Autowired
    private ObjectMapper objectMapper;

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

    /**
     * 向所有订阅者广播一条进度。
     *
     * @param progress 进度快照；为 null 时忽略
     * 副作用：写多个 SSE 连接；序列化失败只记日志，发送失败的连接会被移除
     */
    @Override
    public void publish(SnapshotProgress progress) {
        if (progress == null) {
            return;
        }
        String payload;
        try {
            payload = objectMapper.writeValueAsString(progress);
        } catch (Exception e) {
            log.warn("快照进度序列化失败: {}", progress.getStage(), e);
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("progress").data(payload));
            } catch (Exception e) {
                emitters.remove(emitter);
            }
        }
    }
}
