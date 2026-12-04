package net.kick.bis.types.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 下载任务状态（通用下载管理模块共用）。
 *
 * <p>value 是返回给前端的状态字符串（与前端 DownloadTaskStatus 联合类型一致），
 * desc 是中文描述，仅用于展示或日志。
 */
@Getter
@AllArgsConstructor
public enum DownloadTaskStatusEnum {

    /** 下载完成，文件已落盘并改名 */
    COMPLETED("completed", "已完成"),
    /** 下载失败，error 字段会带失败原因 */
    FAILED("failed", "失败"),
    /** 被用户取消（等待中或下载中均可取消） */
    CANCELLED("cancelled", "已取消"),
    /** 已创建任务，尚未开始下载 */
    PENDING("pending", "排队中"),
    /** 正在下载，进度由 progress / downloadedBytes 表示 */
    DOWNLOADING("downloading", "下载中");

    /** 前端契约值 */
    private final String value;

    /** 中文描述 */
    private final String desc;

    /**
     * Jackson 序列化时输出 value 而不是枚举常量名（PENDING 等）。
     * SSE 与接口返回共用该枚举，必须保持前端能看到小写状态串。
     */
    @JsonValue
    public String getValue() {
        return value;
    }
}
