package net.kick.bis.domain.download.service;

/*
 * 文件职责：通用下载领域服务接口：创建任务、查询快照、取消、清理终态任务。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：DownloadRequest / DownloadTask。
 */

import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.domain.download.model.valobj.DownloadRequest;
import net.kick.bis.domain.download.model.valobj.DownloadTask;
import net.kick.bis.types.enums.DownloadSortEnum;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;

import java.util.List;

/**
 * 通用下载服务。
 *
 * <p>不感知资源类型（工坊 / 直链 / 其它），只负责把 fileUrl 下载到指定目录并维护任务状态，
 * 因此后续新增下载来源时不需要再写一套线程池与进度逻辑。
 */
public interface IDownloadService {

    /**
     * 为每个请求创建任务并提交到线程池。
     *
     * @param requests 下载请求；null 元素、空/非 http(s) 的 fileUrl、空 saveDir 会被跳过
     * @return 任务 ID 列表（全部无效时为空列表）
     * 副作用：写内存任务表、写 download_task 表、广播 pending 事件、提交后台下载
     */
    List<String> start(List<DownloadRequest> requests);

    /**
     * 返回全部任务（库中历史 + 本次进程内活跃），按创建时间升序。
     *
     * @return 任务快照列表
     * 副作用：读 download_task 表；读取活跃任务时持任务锁
     */
    List<DownloadTask> snapshot();

    /**
     * 返回全部任务（库中历史 + 本次进程内活跃），按指定字段与方向排序。
     *
     * @param sort      排序字段：文件名 / Mod 名 / 创建时间 / 更新时间；null 按创建时间
     * @param ascending true 正序 / false 倒序；时间缺失的记录固定排最后
     * @return 任务快照列表
     * 副作用：读 download_task 表；读取活跃任务时持任务锁
     */
    List<DownloadTask> snapshot(DownloadSortEnum sort, boolean ascending);

    /**
     * 按 ID 查询单个任务（优先内存中的活跃任务，其次库中历史记录）。
     *
     * @param taskId 任务 ID
     * @return 任务快照；任务不存在或 ID 为空时返回 null
     * 副作用：读 download_task 表；读取活跃任务时持任务锁
     */
    DownloadTask find(String taskId);

    /**
     * 取消任务：排队中直接置为已取消；下载中只置标记，由下载循环在下一个缓冲区周期中止。
     *
     * @param taskId 任务 ID
     * @return 是否成功标记取消（任务不存在或已是终态返回 false）
     * 副作用：修改任务状态并广播事件；已下载完成的文件不会被删除
     */
    boolean cancel(String taskId);

    /**
     * 清理终态任务（已完成 / 失败 / 已取消）。
     *
     * @return 清理条数；运行中的任务不受影响
     * 副作用：从内存任务表移除终态任务，并逻辑删除 download_task 表中对应行
     */
    int clearFinished();

    /**
     * 删除任务对应的磁盘文件。
     *
     * <p>先经责任链定位真实文件；命中唯一可信候选时直接删除，命中多个候选时返回候选让用户选择。
     * 删除动作按来源分派给对应删除器（工坊移入回收站，直链直接删除）。
     *
     * @param taskId        任务 ID
     * @param chosenPath    用户在候选列表中确认的路径；为空表示自动定位
     * @param removeRecord  文件删除成功后是否同时移除任务记录
     * @return 删除结果（是否删除、是否需要用户选择、候选列表、提示信息）
     * @throws IllegalArgumentException 任务不存在
     * @throws IllegalStateException    任务仍在进行中
     * 副作用：移动或删除磁盘文件；removeRecord 为 true 时同时删除 download_task 行
     */
    DownloadDeleteResult delete(String taskId, String chosenPath, boolean removeRecord);

    /**
     * 只移除任务记录，不触碰磁盘文件。
     *
     * <p>用于文件已经不存在（页面显示「文件已删除」）或任务失败 / 已取消的场景：
     * 这些任务没有可删的文件，用户只需要把记录从列表里清掉。
     *
     * @param taskId 任务 ID
     * @throws IllegalArgumentException 任务不存在
     * @throws IllegalStateException    任务仍在进行中
     * 副作用：从内存任务表移除，并逻辑删除 download_task 表中对应行；不改动磁盘文件
     */
    void remove(String taskId);

    /**
     * 重试失败或已取消的任务：按原下载地址重新建一个任务，并移除旧记录。
     *
     * <p>不续传，从 0 开始重新下载；旧的可下载字节数已经随临时文件删除而失效。
     *
     * @param taskId 任务 ID
     * @return 新任务 ID
     * @throws IllegalArgumentException 任务不存在
     * @throws IllegalStateException    任务不是失败 / 已取消状态，或原下载地址已失效
     * 副作用：写内存任务表、写 download_task 表、广播 pending 事件、提交后台下载；
     *        逻辑删除旧任务记录
     */
    String retry(String taskId);
}
