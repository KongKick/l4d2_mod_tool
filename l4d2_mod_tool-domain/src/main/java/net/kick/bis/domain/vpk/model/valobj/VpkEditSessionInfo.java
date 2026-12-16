package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 编辑会话的对外摘要。
 * 所属领域：vpk。
 * 数据来源：VpkContentService 内存中的写时复制会话。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * VPK 编辑会话摘要。
 *
 * <p>生命周期：会话创建到提交/取消之间；前端用它判断是否可编辑与脏文件数量。
 * 线程安全：不可变值对象。
 */
@Getter
@AllArgsConstructor
public final class VpkEditSessionInfo {

    /** 会话 ID；后续读写与提交都携带 */
    private final String sessionId;

    /** 关联的 VPK 文件名 */
    private final String fileName;

    /** 是否允许编辑 */
    private final boolean editable;

    /** 不允许编辑时的原因 */
    private final String editBlockedReason;

    /** 当前工作区中已修改的文件数 */
    private final int dirtyCount;
}