package net.kick.bis.domain.mod.model.valobj;

/*
 * 文件职责：导出 ZIP 的进度快照，通过 SSE 推送给前端渲染进度条。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：无（纯数据载体，字段与前端契约一致）。
 * 数据流：ModExportService 逐文件更新 → ModExportEventHub 序列化广播 → 前端 EventSource 消费。
 */

import lombok.Data;

/**
 * Mod 导出 ZIP 进度。
 *
 * <p>用于把「准备 → 逐个打包 → 完成」的耗时过程反馈给界面；字段全部为原始类型与字符串，
 * 避免前端额外转换。
 *
 * <p>生命周期：每次导出任务一个实例，逐文件修改后广播，任务结束后不再复用。
 * 线程安全：不保证；由导出线程独占修改，发布时序列化为不可变 JSON 文本。
 *
 * <p>持有的可变状态：全部字段。
 */
@Data
public class ModExportProgress {

    /** 阶段标识：preparing / packing / done / failed */
    private String stage;

    /** 阶段的中文描述，前端直接展示 */
    private String message;

    /** 已完成条目数 */
    private int current;

    /** 总条目数 */
    private int total;

    /** 进度百分比 0-100 */
    private int percent;

    /** 已写入字节数 */
    private long processedBytes;

    /** 预计总字节数；未知时为 0 */
    private long totalBytes;

    /** 当前正在打包的文件名 */
    private String currentFile;

    /** 失败时的错误信息 */
    private String error;
}
