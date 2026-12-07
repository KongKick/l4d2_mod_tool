package net.kick.bis.domain.recycle.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.RecycleKindEnum;

import java.util.List;

/**
 * 回收站条目清单，对应条目目录下的 manifest.json。
 *
 * <p>磁盘是真相来源：本清单记录恢复所需的全部信息；数据库只存摘要索引。
 * 字段名即 JSON 字段名，改动会影响已有条目的兼容性。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleManifest {

    /** 清单结构版本，当前为 1 */
    private int schemaVersion;

    /** 条目 ID（目录名） */
    private String id;

    /** 条目类型：mod / snapshot / backup */
    private String kind;

    /** 展示名称：Mod 为 addoninfo 标题（缺失时退回文件名）；快照为快照名称 */
    private String title;

    /** 移入回收站时间（ISO-8601） */
    private String deletedAt;

    /** 原始文件名（Mod）或快照 ID */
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

    /** 条目目录内的文件（保持原文件名） */
    private List<PayloadFile> files;

    /** Mod 专属信息；kind != mod 时为 null */
    private ModPayload mod;

    /** 快照专属信息；kind != snapshot 时为 null */
    private SnapshotPayload snapshot;

    /** 条目目录内的单个文件。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PayloadFile {
        /** 文件名（含扩展名，保持原样） */
        private String name;
        /** 字节数 */
        private long size;
        /** 是否为 VPK 同名伴随文件 */
        private boolean sidecar;
    }

    /** Mod 恢复所需元数据。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ModPayload {
        /** 一级标签 */
        private String primaryTag;
        /** 二级标签 */
        private List<String> secondaryTags;
        /** 是否隐藏 */
        private boolean hidden;
        /** addonlist 原条目；不存在时为 null */
        private LoadOrderEntry loadOrder;
    }

    /** addonlist 原条目位置与启用值。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LoadOrderEntry {
        /** 文件名 */
        private String name;
        /** 启用值："1" / "0" */
        private String value;
        /** 原位置，从 0 开始 */
        private int index;
    }

    /** 快照恢复所需元数据。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SnapshotPayload {
        /** 快照 ID（目录名） */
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

    /** 解析类型枚举；未知返回 null */
    public RecycleKindEnum kindEnum() {
        return RecycleKindEnum.fromValue(kind);
    }
}
