package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个工坊物品的精简展示视图（解析分组、详情页共用），描述字段按上限截断。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 创意工坊物品详情。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopItem {

    /** 创意工坊物品 ID（Steam publishedfileid，纯数字字符串） */
    private String publishedFileId;
    /** 物品标题 */
    private String title;
    /** 原始文件名（含扩展名），下载时作命名参考 */
    private String filename;
    /** 文件大小，单位：字节；解析不到时为 0 */
    private long fileSizeBytes;
    /** 下载直链（http/https）；需要令牌时可能为空 */
    private String fileUrl;
    /** 预览图 URL（http/https） */
    private String previewUrl;
    /** 作者 Steam 昵称 */
    private String creator;
    /** 物品类型（0=社区物品，2=收藏集） */
    private int fileType;
    /** 物品类型中文说明 */
    private String fileTypeDesc;
    /** 物品描述（原文可能是 HTML/纯文本，过长会截断） */
    private String description;
    /** 描述是否被截断 */
    private boolean descriptionTruncated;
    /** 是否拿到可下载直链 */
    private boolean downloadable;
    /** 远端最后更新时间（ISO-8601 字符串）；未知时为 null */
    private String timeUpdated;
    /** 远端最后更新时间（epoch 秒）；未知时为 null */
    private Long timeUpdatedEpochSec;
}