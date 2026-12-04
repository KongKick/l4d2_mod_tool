package net.kick.bis.domain.mod.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;
import net.kick.bis.types.enums.BatchOpStatusEnum;

/**
 * 批量操作结果。
 */
@Getter
@AllArgsConstructor
public final class BatchOpResult {

    /**
     * 文件名
     */
    private String fileName;

    /**
     * 成功 / 失败
     */
    private BatchOpStatusEnum status;

    /**
     * 结果说明（失败时为异常消息）
     */
    private String message;
}
