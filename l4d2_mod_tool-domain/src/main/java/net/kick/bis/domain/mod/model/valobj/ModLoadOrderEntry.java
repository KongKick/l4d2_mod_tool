package net.kick.bis.domain.mod.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * addonlist.txt 中的单个条目：文件名、启用值与所在位置。
 *
 * <p>删除 Mod 时记录原位置与启用值，恢复时按原位置插回，避免顺序和启用状态丢失。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModLoadOrderEntry {

    /** VPK 文件名（保留磁盘原始大小写） */
    private String name;

    /** 启用值："1" 启用 / "0" 禁用 */
    private String value;

    /** 在文件中的位置，从 0 开始 */
    private int index;
}
