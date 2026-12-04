package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：按任务 ID 取消下载，对应 POST /api/v1/downloads/cancel。
 * 使用方：trigger 层 DownloadController#cancel。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 下载任务 ID 请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadTaskIdRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 下载任务 ID，必填 */
    private String taskId;
}
