package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：写入编辑会话工作区后的文件状态。
 * 所属领域：vpk。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 编辑工作区中的文件状态。
 *
 * <p>线程安全：不可变值对象。
 */
@Getter
@AllArgsConstructor
public final class VpkEditFileInfo {

    /** 条目路径 */
    private final String path;

    /** 当前工作区内容长度，单位字节 */
    private final long sizeBytes;

    /** 会话内已修改文件总数 */
    private final int dirtyCount;
}