package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载更新安装包的下载进度，作为 GET /api/v1/update/download 与 SSE /api/v1/update/stream 的数据载荷。
 * 使用方：trigger 层 UpdateController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 更新安装包下载进度响应。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateProgressDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 阶段：idle 未开始 / downloading 下载中 / done 已完成 / failed 失败 */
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

    /** 对应版本号（如 v0.3.0） */
    private String version;

    /** 下载完成后的安装包绝对路径；未完成时为 null */
    private String filePath;

    /** 失败或取消原因 */
    private String error;
}
