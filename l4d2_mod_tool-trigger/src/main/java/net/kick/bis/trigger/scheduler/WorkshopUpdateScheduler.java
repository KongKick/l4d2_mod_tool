package net.kick.bis.trigger.scheduler;

/*
 * 文件职责：应用启动后按小时触发工坊 Mod 更新检测的调度入口。
 * 所属层次：trigger。
 * 说明：调度器只负责判断「是否到期」，真正的检测逻辑在 WorkshopUpdateService。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.workshop.service.IWorkshopUpdateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Mod 更新检测调度器：启动 30 秒后首次判断，此后每小时判断一次是否距上次成功检查超过 24 小时。
 *
 * <p>生命周期：Spring 单例（@Component）。线程安全：调度线程只读配置并提交异步任务。
 */
@Slf4j
@Component
public class WorkshopUpdateScheduler {

    @Autowired
    private IWorkshopUpdateService workshopUpdateService;

    /**
     * 每小时判断一次是否到期；首次延迟 30 秒，避开应用启动时的数据库与目录初始化。
     * 副作用：可能提交一次后台更新检测
     */
    @Scheduled(initialDelay = 30_000L, fixedDelay = 3_600_000L)
    public void checkDue() {
        try {
            workshopUpdateService.checkIfDue();
        } catch (Exception e) {
            log.warn("工坊更新检测调度失败", e);
        }
    }
}
