package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：回收站条目详情，作为 GET /api/v1/recycle/{id} 的 Response.data。
 * 使用方：trigger 层 RecycleController；由 RecycleDtoConverter 从 domain 的 RecycleItemDetail 映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 回收站条目详情响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleItemDetailResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目 ID */
    private String id;

    /** 类型：mod / snapshot / backup */
    private String kind;

    /** 展示名称：Mod 为 addoninfo 标题；快照为快照名称 */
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

    /** 目录或清单是否损坏；true 时只能彻底删除 */
    private Boolean corrupt;

    /** 损坏原因，正常为 null */
    private String error;

    /** 条目目录内的文件；清单缺失时为 null */
    private List<PayloadFile> files;

    /** Mod 专属信息；非 Mod 或清单缺失时为 null */
    private ModInfo mod;

    /** 快照专属信息；非快照或清单缺失时为 null */
    private SnapshotInfo snapshot;

    /** 条目目录内的单个文件 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PayloadFile implements Serializable {

        private static final long serialVersionUID = 1L;

        /** 文件名（含扩展名，保持原样） */
        private String name;

        /** 字节数 */
        private Long size;

        /** 是否为 VPK 同名伴随文件 */
        private Boolean sidecar;
    }

    /** Mod 恢复相关的清单信息 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ModInfo implements Serializable {

        private static final long serialVersionUID = 1L;

        /** 一级标签 */
        private String primaryTag;

        /** 二级标签 */
        private List<String> secondaryTags;

        /** 删除前是否隐藏 */
        private Boolean hidden;

        /** addonlist 原启用值："1" / "0"；无记录为 null */
        private String loadOrderValue;

        /** addonlist 原位置，从 0 开始；无记录为 null */
        private Integer loadOrderIndex;
    }

    /** 快照恢复相关的清单信息 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SnapshotInfo implements Serializable {

        private static final long serialVersionUID = 1L;

        /** 快照 ID */
        private String snapshotId;

        /** 快照名称 */
        private String name;

        /** 快照类型：filename / full */
        private String type;

        /** 快照创建时间 */
        private String createdAt;

        /** 条目数 */
        private Integer itemCount;

        /** 是否包含 addonlist.txt 快照 */
        private Boolean hasAddonList;
    }
}
