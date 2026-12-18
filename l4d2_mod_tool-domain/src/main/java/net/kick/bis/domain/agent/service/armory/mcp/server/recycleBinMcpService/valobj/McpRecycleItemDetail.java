package net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：回收站条目详情视图：基础信息 + 清单摘要（Mod 标签/隐藏状态/addonlist 记录、快照元数据、条目内文件列表）。
 * 说明：条目内文件列表最多返回 50 个。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 回收站条目详情。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpRecycleItemDetail {

    /** 条目 ID */
    private String id;
    /** 类型：mod / snapshot / backup */
    private String kind;
    /** 类型中文描述 */
    private String kindDesc;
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
    private long sizeBytes;
    /** 条目内文件数 */
    private int fileCount;
    /** 移入回收站时间（ISO-8601） */
    private String deletedAt;
    /** 条目目录是否损坏；true 时只能彻底删除 */
    private boolean corrupt;
    /** 损坏原因；正常为 null */
    private String error;

    /** 是否存在清单（manifest.json）；false 时下面的清单字段无意义 */
    private boolean manifestPresent;

    /** Mod 一级标签（仅 Mod） */
    private String primaryTag;
    /** Mod 二级标签（仅 Mod） */
    @Builder.Default
    private List<String> secondaryTags = new ArrayList<>();
    /** Mod 是否隐藏（仅 Mod） */
    private boolean hidden;
    /** Mod 在 addonlist.txt 中的原条目；无记录时为 null */
    private LoadOrder loadOrder;
    /** 快照专属信息；非快照或清单缺失时为 null */
    private Snapshot snapshot;

    /** 条目内文件总数 */
    private int payloadFilesTotal;
    /** 条目内文件列表是否截断（最多返回 50 个） */
    private boolean payloadFilesTruncated;
    /** 条目内文件列表 */
    @Builder.Default
    private List<PayloadFile> payloadFiles = new ArrayList<>();

    /** addonlist 原条目。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoadOrder {
        /** 文件名 */
        private String name;
        /** 启用值："1" / "0" */
        private String value;
        /** 原位置，从 0 开始 */
        private int index;
    }

    /** 快照恢复元数据。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Snapshot {
        /** 快照 ID */
        private String snapshotId;
        /** 快照名称 */
        private String name;
        /** 快照类型：filename / full */
        private String type;
        /** 快照创建时间 */
        private String createdAt;
        /** 条目数 */
        private int itemCount;
        /** 是否包含 addonlist.txt 快照 */
        private boolean hasAddonList;
    }

    /** 条目内单个文件。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PayloadFile {
        /** 文件名 */
        private String name;
        /** 字节数 */
        private long size;
        /** 是否为 VPK 同名伴随文件 */
        private boolean sidecar;
    }
}