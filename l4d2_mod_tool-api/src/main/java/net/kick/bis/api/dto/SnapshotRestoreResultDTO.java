package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：快照恢复执行结果，对应 POST /api/v1/snapshots/{id}/restore 的 Response.data。
 * 使用方：trigger 层 SnapshotController#restore（由 SnapshotService#restore 执行并汇总）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 快照恢复执行结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotRestoreResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标快照 ID（快照目录名） */
    private String snapshotId;
    /** 实际执行“启用”的文件数，单位：个 */
    private int enabled;
    /** 实际执行“禁用”的文件数，单位：个 */
    private int disabled;
    /** 实际从快照还原内容的文件数，单位：个 */
    private int restored;
    /** 快照中有记录但当前目录已缺失、未能恢复的文件数，单位：个 */
    private int missing;
    /** 执行过程中的逐条说明（中文），无异常时可能为空列表 */
    private List<String> messages;
}
