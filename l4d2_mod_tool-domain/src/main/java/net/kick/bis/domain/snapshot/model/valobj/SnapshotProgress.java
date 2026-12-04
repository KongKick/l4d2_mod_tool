package net.kick.bis.domain.snapshot.model.valobj;

/*
 * 文件职责：快照创建进度快照，通过 SSE 推送给前端渲染进度条。
 * 所属层：domain 层 snapshot 子模块的值对象。
 * 关键依赖：无（纯数据载体，字段与前端契约一致）。
 * 数据流：SnapshotService 在创建过程中逐阶段更新 → SnapshotEventHub 序列化广播 → 前端 EventSource 消费。
 */

import lombok.Data;

/**
 * 快照创建进度。
 *
 * <p>用于把「读取目录 → 收集条目 → 写入压缩包 → 落盘清单」这类耗时阶段反馈给界面。
 * 字段全部为原始类型与字符串，避免前端需要额外转换。
 *
 * <p>生命周期：每次创建任务一个实例，逐阶段修改后广播，任务结束后不再复用。
 * 线程安全：不保证；由创建线程独占修改，发布时序列化为不可变 JSON 文本。
 *
 * <p>持有的可变状态：全部字段。
 */
@Data
public class SnapshotProgress {

    /** 阶段标识：preparing / collecting / packing / writing / done / failed */
    private String stage;

    /** 阶段的中文描述，前端直接展示 */
    private String message;

    /** 已完成条目数 */
    private int current;

    /** 总条目数；未知时为 0 */
    private int total;

    /** 进度百分比 0-100；总数未知时由前端按阶段推进 */
    private int percent;

    /** 已处理字节数，用于显示「已打包 123 MB」 */
    private long processedBytes;

    /** 预计总字节数 */
    private long totalBytes;

    /** 失败时的错误信息 */
    private String error;
}
