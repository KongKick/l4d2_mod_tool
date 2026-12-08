package net.kick.bis.domain.download.service;

/*
 * 文件职责：下载任务详情查询接口。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：DownloadTaskDetail。
 */

import net.kick.bis.domain.download.model.valobj.DownloadTaskDetail;

/**
 * 下载任务详情查询。
 */
public interface IDownloadTaskDetailService {

    /**
     * 读取单个下载任务的详情：任务快照 + 本地文件信息 + Mod 元数据 + 工坊信息。
     *
     * @param taskId 任务 ID
     * @return 详情视图；元数据与工坊信息按可用性逐段补齐
     * @throws IllegalArgumentException 任务不存在
     * 副作用：读 download_task 表、mod_meta 表与磁盘 VPK；工坊来源时发起 HTTP 请求
     */
    DownloadTaskDetail detail(String taskId);
}
