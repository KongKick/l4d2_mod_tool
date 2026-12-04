package net.kick.bis.domain.snapshot.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.SnapshotRestoreActionKindEnum;

/**
 * 快照恢复计划中的单个动作（仅预览，执行前不落地）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotRestoreAction {

    /** 动作类型：启用 / 禁用 / 还原 / 跳过 / 缺失 */
    private SnapshotRestoreActionKindEnum kind;
    /** Mod 显示名（manifest 中记录的名称），用于前端提示 */
    private String modName;
    /** .vpk 文件名（含扩展名），动作的实际作用对象 */
    private String fileName;
    /** 动作说明（中文，如“文件已在目标位置”），可能为 null */
    private String detail;
    /** 涉及文件的大小，单位：字节；恢复类动作为快照内文件大小，其余可能为 null */
    private Long sizeBytes;
}
