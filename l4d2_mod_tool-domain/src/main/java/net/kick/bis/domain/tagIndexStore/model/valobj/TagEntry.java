package net.kick.bis.domain.tagIndexStore.model.valobj;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 单个文件的标签条目（对应 tags.json 的值），主标签 + 副标签列表 + 隐藏标记。 */
@Data
public class TagEntry {
    private String primaryTag = "";
    private List<String> secondaryTags = new ArrayList<>();
    /** 是否隐藏：true 时默认不在列表展示，仅影响界面，不影响游戏加载 */
    private boolean hidden;
}
