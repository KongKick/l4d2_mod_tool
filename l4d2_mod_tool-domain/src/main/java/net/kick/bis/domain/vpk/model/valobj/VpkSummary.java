package net.kick.bis.domain.vpk.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/** 解析结果：版本 + 条目数 + 一级/二级标签 + addoninfo 元数据 */
@Getter
@AllArgsConstructor
public final class VpkSummary {

    private int version;
    private int fileCount;
    private String primaryTag;
    private List<String> secondaryTags;
    private String title;
    private String author;
    private String versionTag;
    private String desc;
}
