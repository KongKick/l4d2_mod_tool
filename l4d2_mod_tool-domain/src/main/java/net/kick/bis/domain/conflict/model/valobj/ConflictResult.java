package net.kick.bis.domain.conflict.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 冲突检测结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictResult {

    /** 发生冲突的文件路径组数（即 conflictGroups 的数量），单位：组 */
    private int totalConflicts;
    /** 参与扫描的 .vpk 数量，单位：个；解析失败的 VPK 不计入其内部条目 */
    private int scannedVpks;
    /** 冲突明细分组列表，元素为 ConflictGroup；无冲突时为空列表 */
    private List<ConflictGroup> conflictGroups;
}
