package net.kick.bis.domain.vpk.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 关键词-标签规则：列表顺序即优先级 */
@Getter
@AllArgsConstructor
public final class KeywordTag {
    private String keyword;
    private String tag;
}
