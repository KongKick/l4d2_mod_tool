package net.kick.bis.domain.mod.model.valobj;

/*
 * 文件职责：一次「外部改名」的检测结果，用于提示用户标签已被自动迁移。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：无。
 * 被谁调用：ModManageService 检测到改名时写入 ModRenameNotifier，trigger 层取走提示前端。
 * 结构说明：不可变值对象，只描述「谁被改成了什么」。
 */

/**
 * 外部改名提示。
 *
 * @param oldFileName 更改前的文件名
 * @param newFileName 更改后的文件名
 * @param migrated    是否已成功迁移标签与隐藏状态
 */
public record ModRenameNotice(String oldFileName, String newFileName, boolean migrated) {
}
