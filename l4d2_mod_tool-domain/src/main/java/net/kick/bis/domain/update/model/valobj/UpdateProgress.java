package net.kick.bis.domain.update.model.valobj;

/*
 * 文件职责：更新安装包的下载进度快照，通过 SSE 推送给前端渲染进度条。
 * 所属领域：update。
 * 关键依赖：无（纯数据载体，字段与前端契约一致）。
 * 数据流：UpdateService 下载线程逐块更新 → UpdateEventHub 序列化广播 → 前端 EventSource 消费。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 更新安装包下载进度。
 *
 * <p>生命周期：每次下载任务一个实例，逐块修改后广播；任务结束后保留最后一份供前端读取。
 * 线程安全：不保证；由下载线程独占修改，发布时序列化为不可变 JSON 文本。
 *
 * <p>持有的可变状态：全部字段。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateProgress {

    /** 阶段标识：idle / downloading / done / failed */
    private String stage;

    /** 阶段的中文描述，前端直接展示 */
    private String message;

    /** 进度百分比 0-100 */
    private int percent;

    /** 已下载字节数 */
    private long downloadedBytes;

    /** 安装包总字节数；未知时为 0 */
    private long totalBytes;

    /** 实时下载速度，单位：字节/秒 */
    private long speedBytesPerSec;

    /** 安装包文件名 */
    private String fileName;

    /** 对应版本号（如 v0.3.2） */
    private String version;

    /** 下载完成后的安装包绝对路径；未完成时为 null */
    private String filePath;

    /** 失败或取消原因 */
    private String error;

    /** 空闲态：尚未开始下载 */
    public static UpdateProgress idle() {
        return UpdateProgress.builder()
                .stage("idle")
                .message("尚未开始下载")
                .build();
    }

    /** 失败态：携带可展示原因 */
    public static UpdateProgress failed(String message) {
        return UpdateProgress.builder()
                .stage("failed")
                .message("下载失败")
                .error(message)
                .build();
    }
}
