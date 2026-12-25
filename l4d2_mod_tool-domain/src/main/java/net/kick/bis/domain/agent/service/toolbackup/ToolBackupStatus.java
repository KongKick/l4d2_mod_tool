package net.kick.bis.domain.agent.service.toolbackup;

/*
 * 文件职责：工具文件备份状态常量。
 * 所属领域：agent。
 */

/**
 * 工具文件备份记录状态值。
 */
public final class ToolBackupStatus {

    /** 已保存写前快照，工具尚未返回 */
    public static final String PENDING = "pending";

    /** 工具正常返回，目标文件已记录修改后状态 */
    public static final String APPLIED = "applied";

    /** 工具抛异常，目标文件可能已被部分修改 */
    public static final String PARTIAL = "partial";

    /** 工具抛异常且目标文件与写前一致 */
    public static final String FAILED = "failed";

    /** 已恢复到写前状态（原文件恢复或新建文件删除） */
    public static final String RESTORED = "restored";

    /** 当前文件与记录不一致或缺少备份，跳过恢复 */
    public static final String SKIPPED_CONFLICT = "skipped_conflict";

    /** 不可逆操作标记（无备份可恢复） */
    public static final String UNSUPPORTED = "unsupported";

    private ToolBackupStatus() {
    }
}