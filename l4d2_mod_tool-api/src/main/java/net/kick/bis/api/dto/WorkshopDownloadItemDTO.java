package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO（嵌套结构）。
 * 职责：作为 WorkshopDownloadRequestDTO#items 的元素，描述一个待下载工坊文件。
 * 使用方：trigger 层 WorkshopController#download → WorkshopDownloadService#start，逐条创建异步下载任务。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * 下载任务入参：前端把解析结果里的可下载项传回后端
 */
@Data
public class WorkshopDownloadItemDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    // TODO(重构): 本类 fileUrl/filename 由前端原样回传并直接用于服务端下载与命名，仅校验 http(s) 前缀、无来源域名白名单，建议后端按 publishedFileId 重新解析下载地址。

    /** 工坊物品 ID（数字字符串），用于生成任务 ID、文件名前缀与失败提示 */
    private String publishedFileId;
    /** 物品标题，仅用于展示；为空时服务端回退为 workshopId */
    private String title;
    /** 期望保存的文件名（含扩展名）；服务端会清洗非法字符，空则按 workshopId 生成 */
    private String filename;
    /** 声明文件大小，单位：字节；用于计算下载进度，未知时可为 0（不代表真实长度） */
    private long fileSize;
    /** 实际下载直链（http/https），服务端据此发起 GET 下载 */
    private String fileUrl;
    /** 预览图 URL，仅用于前端列表展示，服务端不使用 */
    private String previewUrl;
}
