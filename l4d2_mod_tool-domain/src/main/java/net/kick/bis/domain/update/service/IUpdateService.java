package net.kick.bis.domain.update.service;

/*
 * 文件职责：版本检查领域服务接口：请求 GitHub 最新 Release 并缓存结果，负责安装包的应用内下载。
 * 所属领域：update。
 * 关键依赖：UpdateCheckResult、UpdateProgress。
 */

import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.model.valobj.UpdateProgress;

/**
 * 版本检查与安装包下载服务。
 *
 * <p>后端启动后由 trigger 层的启动任务在子线程里调用 {@link #check()}，
 * 前端再通过接口读取最近一次结果，据此在版本号旁决定要不要标红点。
 * 服务不判断「是否比当前版本新」——后端版本号与界面版本号不同源，比较交给前端。
 *
 * <p>检查结果里带上 Release 的安装包信息，前端可直接调用 {@link #startDownload()}
 * 在应用内下载，不需要打开浏览器。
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

    /**
     * 开始下载最近一次检查得到的安装包。
     *
     * <p>已在下载中时直接返回当前进度，不会重复建任务；没有安装包信息时返回失败进度。
     *
     * @return 初始进度快照（阶段为 downloading 或 failed）
     * 副作用：写数据目录下的 updates 文件夹，广播进度事件
     */
    UpdateProgress startDownload();

    /**
     * 读取安装包下载进度，不发起网络请求。
     *
     * @return 当前进度；从未下载过时为 idle
     */
    UpdateProgress progress();

    /**
     * 取消正在进行的安装包下载。
     *
     * @return 是否确实取消了进行中的任务
     * 副作用：置取消标记，下载线程在下一个缓冲区周期中止并删除临时文件
     */
    boolean cancelDownload();
}
