package net.kick.bis.domain.download.adapter.repository;

/*
 * 文件职责：下载任务仓储端口（domain 层的端口定义）。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：DownloadRecord。
 * 数据来源/去向：由 infrastructure 用 SQLite 的 download_task 表实现；只持久化任务元数据与状态跃迁。
 */

import net.kick.bis.domain.download.model.valobj.DownloadRecord;

import java.util.List;

/**
 * 下载任务仓储端口。
 *
 * <p>下载中的高频进度只写内存，仅在创建与状态跃迁时落库，避免每 200ms 一次磁盘写。
 */
public interface IDownloadTaskRepository {

    /**
     * 插入或更新任务记录。
     *
     * @param record 任务记录，id 必填
     * 副作用：写入 download_task 表的一行
     */
    void save(DownloadRecord record);

    /**
     * 查询全部任务记录。
     *
     * @return 按创建时间升序的列表，无数据时返回空列表
     * 副作用：只读 download_task 表
     */
    List<DownloadRecord> findAll();

    /**
     * 按 ID 查询单条任务。
     *
     * @param id 任务 ID
     * @return 对应记录，不存在时返回 null
     * 副作用：只读 download_task 表
     */
    DownloadRecord findById(String id);

    /**
     * 逻辑删除任务记录。
     *
     * @param id 任务 ID；不存在时静默成功
     * 副作用：逻辑删除 download_task 表的一行
     */
    void delete(String id);

    /**
     * 只清空文件路径与修改时间，把任务标记为「文件已删除」，保留记录便于追溯。
     *
     * @param id 任务 ID；不存在时静默成功
     * 副作用：更新 download_task 表中该行的 file_path / file_last_modified / update_time
     */
    void clearFile(String id);

    /**
     * 清空全部终态任务（已完成 / 失败 / 已取消）。
     *
     * @return 删除条数
     * 副作用：逻辑删除 download_task 表中终态的行；运行中的任务不受影响
     */
    int deleteFinished();
}
