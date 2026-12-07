package net.kick.bis.trigger.job;

/*
 * 文件职责：应用启动后的版本检查任务：在子线程里请求 GitHub 最新 Release，不阻塞启动。
 * 所属层：trigger / 任务层。
 * 关键依赖：domain.update 的 IUpdateService、全局 ThreadPoolExecutor（app.config.ThreadPoolConfig）。
 * 数据流：ApplicationReadyEvent → 提交子线程 → UpdateService.check() → 写内存缓存供接口读取。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.service.IUpdateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 启动期版本检查任务。
 *
 * <p>用 ApplicationReadyEvent 而不是 @PostConstruct：此时后端端口已监听，且不会被
 * spring.main.lazy-initialization=true 跳过。任务提交到全局线程池执行，主线程立即返回，
 * 冷启动时间不受 GitHub 网络状况影响。
 *
 * <p>超时保护在 UpdateService 内（连接 5 秒 / 请求 8 秒），网络不可达时任务最多占用约 8 秒，
 * 结果记为 error，不影响其他业务线程。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：自身无状态；检查并发由 UpdateService 内部 CAS 保证。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@Component
public class UpdateCheckJob implements ApplicationListener<ApplicationReadyEvent> {

    @Autowired
    private IUpdateService updateService;

    @Autowired
    private ThreadPoolExecutor threadPoolExecutor;

    /**
     * 启动完成后提交一次版本检查。
     *
     * @param event 应用就绪事件
     * 副作用：占用一个后台线程发起 HTTPS 请求
     */
    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        try {
            threadPoolExecutor.execute(this::runCheck);
        } catch (RejectedExecutionException e) {
            // 线程池队列满时放弃本次自动检查，用户仍可在界面上手动刷新
            log.warn("版本检查任务被线程池拒绝，跳过本次自动检查");
        }
    }

    /** 子线程执行体：异常在此收敛，避免把未捕获异常抛进线程池 */
    private void runCheck() {
        try {
            UpdateCheckResult result = updateService.check();
            log.info("启动期版本检查结束，状态 {}", result.getState());
        } catch (Exception e) {
            log.warn("启动期版本检查异常", e);
        }
    }
}
