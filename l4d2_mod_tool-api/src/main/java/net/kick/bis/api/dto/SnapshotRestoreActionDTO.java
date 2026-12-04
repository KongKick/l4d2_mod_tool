package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应嵌套 DTO。
 * 职责：快照恢复计划中的单个动作，作为 SnapshotRestorePlanDTO#actions 的元素（仅预览，执行前不落地）。
 * 使用方：trigger 层 SnapshotController#plan（由 domain.snapshot.service.SnapshotService#plan 计算）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 快照恢复计划中的单个动作
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotRestoreActionDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** enable / disable / restore / skip / missing */
    private String kind;
    /** Mod 显示名（manifest 中记录的名称），用于前端提示 */
    private String modName;
    /** .vpk 文件名（含扩展名），动作的实际作用对象 */
    private String fileName;
    /** 动作说明（中文，如“文件已在目标位置”），可能为 null */
    private String detail;
    /** 涉及文件的大小，单位：字节；恢复类动作为快照内文件大小，其余可能为 null */
    private Long sizeBytes;
}
