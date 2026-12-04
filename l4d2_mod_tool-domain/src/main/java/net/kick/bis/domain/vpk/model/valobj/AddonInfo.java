package net.kick.bis.domain.vpk.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** addoninfo.txt 解析结果 */
@Getter
@AllArgsConstructor
public final class AddonInfo {
    public static final AddonInfo EMPTY = new AddonInfo("", "", "", "");

    private String title;
    private String author;
    private String version;
    private String desc;
}
