package net.kick.bis.domain.download.service.locator;

/*
 * 文件职责：下载文件定位责任链的装配与执行。
 * 所属领域：download。
 * 关键依赖：AbstractLocateNode 的四个实现节点 + 通用责任链骨架 AbstractLogicLink。
 * 数据来源/去向：用 appendNext 串成单链，从链头 apply 起逐级短路查找。
 */

import net.kick.bis.domain.download.model.valobj.DownloadLocateQuery;
import net.kick.bis.domain.download.model.valobj.FileLocateCandidate;
import net.kick.bis.wrench.structure.link.single.AbstractLogicLink;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * 下载文件定位器：装配责任链并执行。
 *
 * <p>用项目通用的 {@link AbstractLogicLink#appendNext} 把四个节点串成单链：
 * <pre>
 * RecordedPathNode → SameNameNode → IdentityNode → SourcePatternNode
 * </pre>
 * 每个节点命中即短路，未命中自动转发给下一环。
 *
 * <p>新增判定依据时，只需继承 AbstractLocateNode 写一个节点，并在构造函数里追加一行 {@code appendNext}。
 *
 * <p>生命周期：Spring 单例；构造时装配一次链路，之后只读。
 * <p>线程安全：节点无状态，链路结构不可变，可并发调用。
 * <p>持有的可变状态：无（chainHead 在构造后只读）。
 */
@Component
public class DownloadFileLocator {

    /** 链头节点：执行入口 */
    private final AbstractLocateNode chainHead;

    @Autowired
    public DownloadFileLocator(RecordedPathNode recordedPathNode,
                               SameNameNode sameNameNode,
                               IdentityNode identityNode,
                               SourcePatternNode sourcePatternNode) {
        // 顺序即优先级：越靠前越可信、代价越低；命中即短路
        recordedPathNode
                .appendNext(sameNameNode)
                .appendNext(identityNode)
                .appendNext(sourcePatternNode);
        this.chainHead = recordedPathNode;
    }

    /**
     * 从链头执行定位，返回命中的候选（已去重）。
     *
     * @param query 定位查询
     * @return 候选列表；全部未命中时为空列表
     * 副作用：只读磁盘（存在性判断与属性读取）
     */
    public List<FileLocateCandidate> locate(DownloadLocateQuery query) {
        if (query == null) {
            return List.of();
        }
        LocateContext context = new LocateContext(AbstractLocateNode.safeRoot(query.getSaveDir()));
        if (context.root() == null) {
            return List.of();
        }
        try {
            return dedupe(chainHead.apply(query, context));
        } catch (Exception e) {
            // 节点内部已各自兜底，这里只防御性返回空，删除流程会提示「文件未找到」
            return List.of();
        }
    }

    /** 按绝对路径去重，保留首次命中的顺序与标记 */
    private List<FileLocateCandidate> dedupe(List<FileLocateCandidate> hits) {
        if (hits == null || hits.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<FileLocateCandidate> result = new ArrayList<>(hits.size());
        for (FileLocateCandidate hit : hits) {
            if (hit == null || hit.getPath() == null) {
                continue;
            }
            String key = hit.getPath().toLowerCase(Locale.ROOT);
            if (seen.add(key)) {
                result.add(hit);
            }
        }
        return result;
    }
}
