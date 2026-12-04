package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：删除下载任务对应文件的请求体，对应 POST /api/v1/downloads/delete。
 * 使用方：trigger 层 DownloadController#delete。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 删除下载文件请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadDeleteRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 任务 ID，必填 */
    private String taskId;

    /** 用户在候选列表中选择的文件路径；为空表示由后端自动定位 */
    private String path;

    /** 文件删除成功后是否同时移除任务记录 */
    private boolean removeRecord;
}
