package net.kick.bis.domain.mod.service;

import net.kick.bis.domain.mod.model.valobj.ModRenameNotice;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 外部改名通知暂存器。
 *
 * <p>改名检测发生在扫描（listMods）里，但提示需要随列表接口一起返回给前端。
 * 本类只保存「上一次扫描检测到的改名」；列表接口读取后立即清空，避免重复提示。
 *
 * <p>生命周期：Spring 单例。
 * 线程安全：方法均加锁；读写都很短，锁竞争可忽略。
 * 可变状态：pending 列表。
 */
@Component
public class ModRenameNotifier {

    private final List<ModRenameNotice> pending = new ArrayList<>();

    /**
     * 记录一次检测到的改名。
     *
     * @param notice 改名信息
     */
    public synchronized void add(ModRenameNotice notice) {
        if (notice != null) {
            pending.add(notice);
        }
    }

    /**
     * 取出并清空全部待提示项。
     *
     * @return 本次扫描检测到的改名列表；没有时为空的不可变列表
     */
    public synchronized List<ModRenameNotice> drain() {
        if (pending.isEmpty()) {
            return List.of();
        }
        List<ModRenameNotice> result = List.copyOf(pending);
        pending.clear();
        return result;
    }
}
