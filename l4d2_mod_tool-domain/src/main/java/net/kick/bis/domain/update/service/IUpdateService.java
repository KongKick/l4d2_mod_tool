package net.kick.bis.domain.update.service;

/*
 * 文件职责：版本检查领域服务接口：请求 GitHub 最新 Release 并缓存结果。
 * 所属领域：update。
 * 关键依赖：UpdateCheckResult。
 */

import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;

/**
 * 版本检查服务。
 *
 * <p>后端启动后由 trigger 层的启动任务在子线程里调用 {@link #check()}，
 * 前端再通过接口读取最近一次结果，据此在版本号旁决定要不要标红点。
 * 服务不判断「是否比当前版本新」——后端版本号与界面版本号不同源，比较交给前端。
 */
public interface IUpdateService {

    /**
     * 请求 GitHub 最新 Release，覆盖缓存中的检查结果。
     *
     * <p>本方法不抛异常：网络不可达、超时、返回异常都会转换成 {@code error} 状态的结果。
     *
     * @return 本次检查结果
     * 副作用：发起一次 HTTPS 请求；成功后更新内存缓存
     */
    UpdateCheckResult check();

    /**
     * 读取最近一次检查结果，不发起网络请求。
     *
     * @return 当前结果；后端刚启动、检查尚未完成时为 {@code pending}
     */
    UpdateCheckResult current();
}
