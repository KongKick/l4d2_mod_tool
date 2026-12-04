package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应嵌套 DTO。
 * 职责：一组互相覆盖的 VPK 及其共同包含的文件，作为 ConflictResultDTO#conflictGroups 的元素。
 * 使用方：trigger 层 ConflictController#check（由 ConflictService#check 组装）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 一组互相覆盖的 VPK 及其冲突文件
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictGroupDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 涉及本组冲突的 VPK 列表（≥2 个），元素为 ConflictVpkDTO */
    private List<ConflictVpkDTO> vpkFiles;
    /** 冲突文件路径列表（VPK 内部相对路径，如 materials/xxx.vmt）；按上限截断，截断时 filesTruncated=true */
    private List<String> files;
    /** 冲突文件总数，单位：个；未截断时等于 files.size() */
    private int fileCount;
    /** files 是否被截断（冲突文件过多时仅返回前若干条用于展示） */
    private boolean filesTruncated;
    /** critical / warning / info */
    private String severity;
}
