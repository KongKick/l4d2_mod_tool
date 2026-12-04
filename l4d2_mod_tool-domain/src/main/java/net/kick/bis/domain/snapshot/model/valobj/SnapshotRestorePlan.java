package net.kick.bis.domain.snapshot.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.SnapshotTypeEnum;

import java.util.List;

/**
 * 快照恢复预览计划（尚未改动任何文件）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotRestorePlan {

    /** 目标快照 ID（快照目录名） */
    private String snapshotId;
    /** 快照类型：仅文件名 / 完整文件 */
    private SnapshotTypeEnum type;
    /** 计划执行的动作列表（按执行顺序），预览阶段不会改动文件 */
    private List<SnapshotRestoreAction> actions;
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
