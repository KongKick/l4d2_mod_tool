package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“创建工坊下载任务”接口的请求体，对应 POST /api/v1/workshop/download。
 * 使用方：trigger 层 WorkshopController#download 读取 items 后交给 WorkshopDownloadService#start 创建异步下载任务。
 */

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 工坊下载请求，携带本次需要下载的物品条目列表。
 * <p>
 * JSON 字段来源：前端把 /api/v1/workshop/parse 解析结果中 downloadable=true 的条目（WorkshopItemDTO）
 * 原样回传；列表为空时接口返回 0002“没有可下载的文件”。
 */
@Data
public class WorkshopDownloadRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待下载条目列表，可空；元素为前端回传的 WorkshopDownloadItemDTO，服务端逐条创建任务 */
    private List<WorkshopDownloadItemDTO> items;
}
