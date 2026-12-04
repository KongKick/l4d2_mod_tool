package net.kick.bis.domain.mod.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * addonlist.txt 的读取结果。
 *
 * <p>数据来源：addons 目录上一级的 addonlist.txt，由 ModLoadOrderService 解析。
 * <p>职责边界：只承载「文件是否存在」与条目顺序；条目的启用值（0/1）只在保存时用于原样保留，
 * 不对外暴露，避免前端误以为加载顺序与启停状态是同一件事。
 */
@Getter
@AllArgsConstructor
public final class ModLoadOrder {

    /** addonlist.txt 是否存在 */
    private final boolean exists;

    /** 文件中的条目顺序（文件名，可能包含已失效/已禁用条目的旧记录） */
    private final List<String> names;
}
