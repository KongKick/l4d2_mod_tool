package net.kick.bis.test.wrench.link.single;

import net.kick.bis.test.wrench.link.material.DynamicContext;
import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;

/**
 * single 单链版运行入口：直接右键 Run main()，无需 Spring。
 *
 * ═══════════════════════════════════════════════════════════
 *  经典责任链长这样（每个节点自己持有 next 指针）：
 *
 *   请求 ──→ [库存节点] ──→ [次数节点] ──→ [抽奖节点] ──→ 结果
 *               │ 拦截         │ 拦截          │
 *               └→ 兜底结果    └→ 次数不足      └→ 中奖结果
 *
 *  对应 framework（net.kick.bis.wrench.structure.link.single）：
 *    ILogicChainArmory  —— next() / appendNext()：链表的"指针"抽象
 *    ILogicLink         —— 在指针之上加 apply()：节点既能被串又能干活
 *    AbstractLogicLink  —— 帮你存好 next，业务里只需 return next(p, ctx)
 * ═══════════════════════════════════════════════════════════
 *
 * 两个关键理解点：
 *  1. 节点有状态（next 指针挂在节点身上）→ 每条链要 new 一套新节点，不能单例复用！
 *  2. "传递"是节点自己显式调 next(p, ctx) —— 拦截还是放行，由每个节点自己决定。
 */
public class SingleChainTest {

    public static void main(String[] args) throws Exception {
        // ───── ① 装配：把节点串成一条链（appendNext 返回下一个节点，所以能链式写）─────
        StockRuleNode stockNode = new StockRuleNode();
        stockNode.appendNext(new TimesRuleNode())
                 .appendNext(new DrawRuleNode());
        // 注意：不能写成 stockNode.appendNext(a).appendNext(b).appendNext(stockNode) —— 会成环
        // 装配完成后，链的入口就是第一个节点 stockNode

        // ───── ② 三个场景，同一条链 ─────
        scenario("场景1：库存10、次数3 → 全链走通 → 中奖", "u001", 10, 3, stockNode);
        scenario("场景2：库存0          → 节点1拦截 → 兜底", "u002", 0, 3, stockNode);
        scenario("场景3：库存10、次数0   → 节点2拦截 → 次数不足", "u003", 10, 0, stockNode);
    }

    private static void scenario(String title, String userId, int stock, int times,
                                 StockRuleNode chainEntry) throws Exception {
        System.out.println("════════════════════════════════════════════════");
        System.out.println("▶ " + title);

        DynamicContext ctx = new DynamicContext();
        ctx.setStock(stock);
        ctx.setTimes(times);

        Response response = chainEntry.apply(new RequestParameter(userId), ctx);

        System.out.println("◀ 最终结果：" + response);
        System.out.println();
    }
}
