package net.kick.bis.domain.agent.service.toolbackup;

/*
 * 文件职责：工具效果记录类型常量（区分文件快照、数据库元数据快照与不可逆操作标记）。
 * 所属领域：agent。
 */

/**
 * ai_chat_tool_backup.effect_kind 取值。
 */
public final class ToolBackupEffectKind {

    /** 文件路径写前快照（单文件内容快照 + 写后哈希） */
    public static final String FILE = "file";

    /** 数据库元数据快照（mod_tag/mod_meta/mod_identity/recycle_item/snapshot 等表的相关行） */
    public static final String METADATA = "metadata";

    /** 不可逆清理工具调用标记：回滚时只能提示无法恢复，不做任何恢复动作 */
    public static final String UNSUPPORTED = "unsupported";

    private ToolBackupEffectKind() {
    }
}