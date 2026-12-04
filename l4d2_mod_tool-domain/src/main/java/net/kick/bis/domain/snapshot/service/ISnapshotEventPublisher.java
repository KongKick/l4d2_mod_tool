package net.kick.bis.domain.snapshot.service;

/*
 * 文件职责：快照创建进度的发布接口，领域服务只依赖此接口，具体传输方式（SSE）由实现方决定。
 * 所属层：domain 层 snapshot 子模块的端口（port）。
 * 关键依赖：SnapshotProgress 值对象。
 * 数据流：SnapshotService.create() 调用 publish → 具体实现广播到前端。
 */

import net.kick.bis.domain.snapshot.model.valobj.SnapshotProgress;

/**
 * 快照进度事件发布器。
 *
 * <p>把进度上报与具体传输层解耦：领域层不感知 SSE / WebSocket 等细节，
 * 也便于在没有订阅者时静默忽略。
 */
public interface ISnapshotEventPublisher {

    /**
     * 发布一条进度。
     *
     * @param progress 进度快照；无订阅者或发送失败由实现方忽略，不影响创建流程
     * 副作用：由实现方决定（当前为广播 SSE 事件）
     */
    void publish(SnapshotProgress progress);
}
