package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：快照恢复预览计划，对应 GET /api/v1/snapshots/{id}/plan 的 Response.data。
 * 使用方：trigger 层 SnapshotController#plan（由 SnapshotService#plan 计算，不修改任何文件）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 快照恢复计划（预览用，尚未改动任何文件）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotRestorePlanDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标快照 ID（快照目录名） */
    private String snapshotId;
    /** filename / full */
    private String type;
    /** 计划执行的动作列表（按执行顺序），元素为 SnapshotRestoreActionDTO；预览阶段不会改动文件 */
    private List<SnapshotRestoreActionDTO> actions;
    /** 阻断项（中文），非空时禁止执行恢复，如“快照缺少 payload.zip” */
    private List<String> blockers;
    /** 警告项（中文），不阻止执行，如文件名冲突提示 */
    private List<String> warnings;
    /** 没有阻断项时才允许执行 */
    private boolean executable;
    /** 需启用（从 disabled 移回根目录）的文件数，单位：个 */
    private int enableCount;
    /** 需禁用（从根目录移入 disabled）的文件数，单位：个 */
    private int disableCount;
    /** 需从快照还原（写回文件内容）的文件数，单位：个（仅 full 类型可能非 0） */
    private int restoreCount;
    /** 无需处理/跳过的文件数，单位：个 */
    private int skipCount;
    /** 快照中存在但当前目录缺失、无法恢复的文件数，单位：个 */
    private int missingCount;
}
