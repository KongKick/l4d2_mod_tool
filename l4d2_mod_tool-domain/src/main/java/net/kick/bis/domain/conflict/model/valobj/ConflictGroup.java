package net.kick.bis.domain.conflict.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.ConflictSeverityEnum;

import java.util.List;

/**
 * 一组互相覆盖的 VPK 及其冲突文件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictGroup {

    /** 涉及本组冲突的 VPK 列表（≥2 个），元素为 ConflictVpk */
    private List<ConflictVpk> vpkFiles;
    /** 冲突文件路径列表（VPK 内部相对路径，如 materials/xxx.vmt）；按上限截断，截断时 filesTruncated=true */
    private List<String> files;
    /** 冲突文件总数，单位：个；未截断时等于 files.size() */
    private int fileCount;
    /** files 是否被截断（冲突文件过多时仅返回前若干条用于展示） */
    private boolean filesTruncated;
    /** 严重级别：CRITICAL / WARNING / INFO */
    private ConflictSeverityEnum severity;
}
