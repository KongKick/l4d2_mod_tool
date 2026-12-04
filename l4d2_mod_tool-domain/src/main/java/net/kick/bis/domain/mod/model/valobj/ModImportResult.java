package net.kick.bis.domain.mod.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;
import net.kick.bis.types.enums.ModImportStatusEnum;

/**
 * 内部结果载体.
 */
@Getter
@AllArgsConstructor
public final class ModImportResult {

    /**
     * 源文件路径
     */
    private String source;

    /**
     * 目标文件名（zip 场景为第一个导入的 VPK）
     */
    private String fileName;

    /**
     * 已导入 / 已跳过 / 失败
     */
    private ModImportStatusEnum status;

    /**
     * 面向用户的说明
     */
    private String message;
}
