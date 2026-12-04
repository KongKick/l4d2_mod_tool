package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：工坊物品详情模型，被 WorkshopGroupDTO、WorkshopDetailViewDTO、WorkshopParseResultDTO 复用。
 * 使用方：trigger 层 WorkshopController 的 /parse 与 /detail 接口（由 WorkshopService 解析 Steam 页面得到）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 工坊物品详情
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopItemDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    // TODO(重构): 本类 fileType 以 int 魔法值（2=合集）表达类型，同 WorkshopListItemDTO#fileType，建议抽为枚举或常量。

    /** 工坊物品 ID（Steam publishedfileid，纯数字字符串） */
    private String publishedFileId;
    /** 物品标题 */
    private String title;
    /** 原始文件名（Steam 上是 title 的变体，含扩展名）；下载时作命名参考，前端可改 */
    private String filename;
    /** 文件大小，单位：字节；解析不到时为 0 */
    private long fileSize;
    /** 下载直链（http/https）；Steam 需要令牌时可能为空，此时 downloadable=false */
    private String fileUrl;
    /** 预览图 URL（http/https） */
    private String previewUrl;
    /** 作者（Steam 昵称） */
    private String creator;
    /** 物品描述（HTML/纯文本原样返回，未清洗） */
    private String description;
    /** 2 = 合集 */
    private int fileType;
    /** 是否拿到可下载直链 */
    private boolean downloadable;
}
