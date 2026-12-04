package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应嵌套 DTO。
 * 职责：冲突组中涉及的单个 VPK 信息，作为 ConflictGroupDTO#vpkFiles 的元素。
 * 使用方：trigger 层 ConflictController#check（由 ConflictService#check 组装）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 冲突组中涉及的单个 VPK
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictVpkDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** .vpk 文件名（含扩展名） */
    private String name;
    /** .vpk 绝对路径 */
    private String path;
    /** Mod 标题（addoninfo.txt 的 addontitle），取不到时为文件名 */
    private String title;
    /** root / workshop */
    private String location;
}
