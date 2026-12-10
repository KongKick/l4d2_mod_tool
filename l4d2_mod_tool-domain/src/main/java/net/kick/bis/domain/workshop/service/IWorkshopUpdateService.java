package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊 Mod 更新检测的领域服务接口。
 * 所属领域：workshop。
 * 数据流：读取本地 .meta → 批量查远端 time_updated → 比较 downloaded_at → 回写 time_updated。
 */

import net.kick.bis.domain.workshop.model.valobj.WorkshopUpdateResult;

/**
 * Mod 更新检测服务。
 */
public interface IWorkshopUpdateService {

    /**
     * 同步执行一次更新检测。
     *
     * @return 检测结果；没有候选 Mod 时 checked=false
     * @throws IllegalStateException 未配置 addons 目录、正在检测或上游整体失败
     * 副作用：读取磁盘 .meta、发起工坊批量 HTTP 请求、回写 .meta 与 app_config
     */
    WorkshopUpdateResult check();

    /**
     * 异步触发一次检测；已有检测在运行时直接返回。
     * 副作用：提交后台任务，不阻塞调用线程。
     */
    void checkAsync();

    /**
     * 按配置判断是否到期：开启更新检测且距上次成功检查超过 24 小时时异步执行。
     * 副作用：可能提交后台任务
     */
    void checkIfDue();
}
