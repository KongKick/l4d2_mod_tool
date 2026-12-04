package net.kick.bis.domain.mod.model.valobj;

/*
 * 文件职责：移动 Mod 文件的汇总结果值对象。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：无。
 * 被谁调用：ModManageService#moveToDirectory 返回给 trigger 层 Converter。
 * 结构说明：不可变值对象；单项失败不中断其余文件。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * 移动 Mod 文件结果。
 *
 * <p>生命周期：每次移动操作新建，只用于返回。
 * <p>线程安全：不可变，可安全共享。
 */
@Getter
@AllArgsConstructor
public final class ModMoveResult {

    /** 成功移动的 VPK 数 */
    private final int successCount;

    /** 失败说明（中文），每个失败文件一条 */
    private final List<String> errors;

    /** 失败数，等于 errors 的大小 */
    public int getFailCount() {
        return errors == null ? 0 : errors.size();
    }
}
