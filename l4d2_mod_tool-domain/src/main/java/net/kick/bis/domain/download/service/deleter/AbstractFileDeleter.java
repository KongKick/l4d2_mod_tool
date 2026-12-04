package net.kick.bis.domain.download.service.deleter;

/*
 * 文件职责：下载文件删除器基类：统一异常处理与结果构造。
 * 所属领域：download。
 * 关键依赖：DownloadDeleteContext / DownloadDeleteResult。
 * 数据来源/去向：各来源删除器继承，子类只需实现 doDelete。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.download.adapter.port.IDownloadedFileDeleter;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteContext;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;

import java.util.List;

/**
 * 删除器模板：统一异常捕获与结果封装，子类只关注「怎么删」。
 *
 * <p>生命周期：Spring 单例（子类被 @Component 注册）。
 * <p>线程安全：子类无实例状态，可并发调用。
 * <p>持有的可变状态：无。
 */
@Slf4j
public abstract class AbstractFileDeleter implements IDownloadedFileDeleter {

    @Override
    public DownloadDeleteResult delete(DownloadDeleteContext context) {
        FileLocateCandidate candidate = context == null ? null : context.getCandidate();
        if (candidate == null) {
            return DownloadDeleteResult.builder()
                    .deleted(false)
                    .message("没有可删除的文件")
                    .build();
        }
        try {
            String message = doDelete(context, candidate);
            return DownloadDeleteResult.builder()
                    .deleted(true)
                    .candidates(List.of(candidate))
                    .message(message)
                    .build();
        } catch (Exception e) {
            log.warn("删除下载文件失败: {} ({})", candidate.getPath(), e.toString());
            return DownloadDeleteResult.builder()
                    .deleted(false)
                    .candidates(List.of(candidate))
                    .message("删除失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()))
                    .build();
        }
    }

    /**
     * 执行真正的删除动作。
     *
     * @param context   删除上下文
     * @param candidate 已确认的文件
     * @return 面向用户的成功提示
     * @throws Exception 删除失败
     * 副作用：移动或删除磁盘文件
     */
    protected abstract String doDelete(DownloadDeleteContext context, FileLocateCandidate candidate) throws Exception;
}
