package net.kick.bis.domain.snapshot.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 快照清单模型，对应快照目录下的 manifest.json。
 *
 * <p>schemaVersion 用于拒绝未来版本的清单；type 以字符串持久化（filename / full），
 * 读取后由 SnapshotService 解析为 {@link net.kick.bis.types.enums.SnapshotTypeEnum}。
 *
 * <p>字段名即 JSON 字段名，改动会影响已有快照的兼容性。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotManifest {

    /** 清单结构版本，当前为 1 */
    private int schemaVersion;
    /** 快照 ID（快照目录名） */
    private String id;
    /** 用户可见名称 */
    private String name;
    /** 快照类型：filename / full（字符串形式持久化，保持向后兼容） */
    private String type;
    /** 创建时间 */
    private String createdAt;
    /** 快照对应的 addons 根目录 */
    private String sourceRoot;
    /** addons 上一级目录中 addonlist.txt 的信息 */
    private AddonList addonList;
    /** 快照包含的 VPK 条目 */
    private List<Item> items;
    /** 快照内文件总字节数 */
    private long totalBytes;

    /** addons 上一级目录中 addonlist.txt 的存在性、大小与哈希。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AddonList {
        private boolean exists;
        private long size;
        private String sha256;
    }

    /** 快照中的一个 VPK（full 类型含 size/sha256 与伴随文件列表）。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private String name;
        private long size;
        private String modifiedAt;
        private String sha256;
        private List<Sidecar> sidecars;
    }

    /** VPK 的同名伴随文件（预览图 /.meta），full 快照中一并备份并校验。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Sidecar {
        private String name;
        private long size;
        private String sha256;
    }
}
