package net.kick.bis.domain.download.adapter.port;

/*
 * 文件职责：下载进度事件发布端口（domain 层的端口定义）。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：DownloadTask。
 * 数据来源/去向：由 DownloadService 在状态变化时调用，infrastructure / trigger 层的实现负责推给前端。
 */

import net.kick.bis.domain.download.model.valobj.DownloadTask;

/**
 * 下载进度事件发布端口。
 *
 * <p>实现方负责实际的推送通道（当前为 SSE），领域层只表达「状态变了，需要广播」。
 */
public interface IDownloadEventPublisher {

    /**
     * 广播一条任务状态。
     *
     * @param task 任务快照；为 null 时忽略
     * 副作用：由实现方决定（写 SSE 连接等）
     */
    void publish(DownloadTask task);
}
