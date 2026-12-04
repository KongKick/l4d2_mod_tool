package net.kick.bis.domain.conflict.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.ModLocationEnum;

/**
 * 冲突组中涉及的单个 VPK
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictVpk {

    /** .vpk 文件名（含扩展名） */
    private String name;
    /** .vpk 绝对路径 */
    private String path;
    /** Mod 标题（addoninfo.txt 的 addontitle），取不到时为文件名 */
    private String title;
    /** ROOT / WORKSHOP */
    private ModLocationEnum location;
}
