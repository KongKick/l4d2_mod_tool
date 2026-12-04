package net.kick.bis.domain.mod.service;

/*
 * 文件职责：Mod 导出进度的发布接口，领域服务只依赖此接口，具体传输方式（SSE）由实现方决定。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：ModExportProgress 值对象。
 * 数据流：ModExportService.exportZip() 调用 publish → 具体实现广播到前端。
 */

import net.kick.bis.domain.mod.model.valobj.ModExportProgress;

/**
 * Mod 导出进度事件发布器。
 *
 * <p>把进度上报与传输层解耦：领域层不感知 SSE 细节，也便于没有订阅者时静默忽略。
 */
public interface IModExportEventPublisher {

    /**
     * 发布一条导出进度。
     *
     * @param progress 进度快照；无订阅者或发送失败由实现方忽略，不影响导出流程
     * 副作用：由实现方决定（当前为广播 SSE 事件）
     */
    void publish(ModExportProgress progress);
}
