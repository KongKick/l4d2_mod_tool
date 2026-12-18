package net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：快照恢复预览计划视图（未改动磁盘）：动作列表最多 100 条、阻断项与警告各最多 50 条。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 快照恢复计划。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpSnapshotRestorePlan {

    /** 目标快照 ID */
    private String snapshotId;
    /** 快照类型：filename / full */
    private String type;
    /** 类型中文描述 */
    private String typeDesc;
    /** 无阻断项时才允许执行 */
    private boolean executable;
    /** 需启用（disabled → 根目录）文件数 */
    private int enableCount;
    /** 需禁用（根目录 → disabled）文件数 */
    private int disableCount;
    /** 需从快照还原内容文件数（仅 full） */
    private int restoreCount;
    /** 跳过文件数 */
    private int skipCount;
    /** 快照记录但当前目录缺失文件数 */
    private int missingCount;

    /** 动作总数 */
    private int actionsTotal;
    /** 动作列表是否截断（最多 100 条） */
    private boolean actionsTruncated;
    /** 计划动作列表 */
    @Builder.Default
    private List<Action> actions = new ArrayList<>();

    /** 阻断项列表（最多 50 条） */
    @Builder.Default
    private List<String> blockers = new ArrayList<>();
    /** 阻断项是否截断 */
    private boolean blockersTruncated;
    /** 警告项列表（最多 50 条） */
    @Builder.Default
    private List<String> warnings = new ArrayList<>();
    /** 警告项是否截断 */
    private boolean warningsTruncated;

    /** 单个恢复动作。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Action {
        /** 动作类型：enable / disable / restore / skip / missing */
        private String kind;
        /** 动作类型中文描述 */
        private String kindDesc;
        /** Mod 显示名 */
        private String modName;
        /** VPK 文件名 */
        private String fileName;
        /** 动作说明 */
        private String detail;
        /** 涉及文件字节数 */
        private Long sizeBytes;
    }
}