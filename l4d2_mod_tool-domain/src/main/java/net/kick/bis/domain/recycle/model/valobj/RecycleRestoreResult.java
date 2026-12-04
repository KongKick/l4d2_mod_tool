package net.kick.bis.domain.recycle.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 回收站恢复结果：逐条目返回成功/跳过/失败。
 *
 * <p>批量恢复单项失败不影响其余；已成功的条目不回滚。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleRestoreResult {

    /** 成功恢复数 */
    private int restored;
    /** 因冲突被跳过数 */
    private int skipped;
    /** 失败数 */
    private int failed;

    /** 逐条消息 */
    @Builder.Default
    private List<String> messages = new ArrayList<>();
}
