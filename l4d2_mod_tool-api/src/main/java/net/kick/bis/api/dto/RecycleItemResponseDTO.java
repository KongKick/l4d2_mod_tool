package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：回收站列表项，作为 GET /api/v1/recycle 的 Response.data 列表元素。
 * 使用方：trigger 层 RecycleController；由 RecycleDtoConverter 从 domain 的 RecycleItemSummary 映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 回收站条目响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleItemResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目 ID */
    private String id;

    /** 类型：mod / snapshot / backup */
    private String kind;

    /** 展示名称 */
    private String title;

    /** 原始文件名或快照 ID */
    private String originalName;

    /** 原始绝对路径 */
    private String originalPath;

    /** Mod 原位置：root / disabled / workshop；快照为 null */
    private String originalLocation;

    /** 原 addons 根目录 */
    private String originalRoot;

    /** 占用字节数 */
    private Long sizeBytes;

    /** 条目内文件数 */
    private Integer fileCount;

    /** 回收站内目录绝对路径 */
    private String payloadDir;

    /** 移入回收站时间（ISO-8601） */
    private String deletedAt;

    /** 记录创建时间（ISO-8601），用于列表排序 */
    private String createdAt;

    /** 记录最后更新时间（ISO-8601），用于列表排序 */
    private String updatedAt;

    /** 目录或清单是否损坏；true 时只能彻底删除 */
    private Boolean corrupt;

    /** 损坏原因，正常为 null */
    private String error;
}
