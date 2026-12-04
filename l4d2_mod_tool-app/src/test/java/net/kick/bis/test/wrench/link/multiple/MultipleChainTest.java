package net.kick.bis.test.wrench.link.multiple;

import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.LinkArmory;
import net.kick.bis.wrench.structure.link.multiple.chain.BusinessLinkedList;


/**
 * multiple 链表版运行入口（框架优化后）：直接右键 Run main()，无需 Spring。
 *
 * ═══════════════════════════════════════════════════════════════════
 *  这套代码 = 手写双向链表(SimpleLinkedList) + 责任链(BusinessLinkedList)：
 *
 *    请求 ──→ [黑名单过滤链]──→ [库存]──→ [次数]──→ [抽奖] ──→ 结果
 *            （本身就是一条链！）    │stop      │stop       │
 *                                   └→ 兜底    └→ 次数不足  └→ 中奖
 *
 *  对应 framework（net.kick.bis.wrench.structure.link.multiple）：
 *    SimpleLinkedList      —— 手写双向链表数据结构（仿 JDK LinkedList）
 *    DynamicContext        —— ★框架内置上下文：proceed 继续标志 + KV 数据存取
 *    ILogicHandler         —— 节点接口：next() 放行 / stop(result) 拦截
 *    BusinessLinkedList    —— 神来之笔：它继承 SimpleLinkedList 又实现 ILogicHandler
 *                             ⇒ "整条链本身也是一个节点"，链可以套链！
 *                             apply() 循环里检测 ctx.isProceed()，false 立即终止
 *    LinkArmory            —— 兵器库：把一组节点按顺序装配成链（已挪进 multiple 包）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 本次框架优化的三个变化（对比旧版）：
 *  1. 上下文不再要求业务自定义 —— 直接用框架 DynamicContext，setValue/getValue 存取
 *  2. 节点语义显式化 —— return next() 放行 / return stop(ctx, result) 拦截，
 *     不再靠"返回 null = 继续"这种隐式约定
 *  3. 链表循环由 proceed 控制 —— 节点调 stop() 后 isProceed=false，循环立即终止
 *
 * ★★ 新语义最重要的规矩：凡是"要产出最终结果"的节点（包括链尾！），一律用 stop()。
 *    如果链尾直接 return 结果而不调 stop()，proceed 仍为 true，
 *    BusinessLinkedList.apply() 的循环会走完并 return null —— 结果被静默丢弃。
 *    （所以看到"最终结果：null"时，先检查是不是有节点忘了 stop()）
 *
 * 和 single 版的核心差异（不变）：
 *   single：节点持有 next 指针 → 节点有状态，每条链要 new 一套节点
 *   multiple：链表持有全部节点 → 节点无状态可单例，支持动态增删与链中链
 */
public class MultipleChainTest {

    public static void main(String[] args) throws Exception {

        // ───── ① 装配一条"黑名单过滤链"：注意它也是 ILogicHandler，可以整体塞进别的链 ─────
        BusinessLinkedList<RequestParameter, DynamicContext, Response> blacklistChain =
                new BusinessLinkedList<>("黑名单过滤链");
        blacklistChain.add(BlackUserHandler.INSTANCE);

        // ───── ② LinkArmory 装配总链：黑名单链 + 三个业务节点 ─────
        //         这就是"链中链"：blacklistChain 在总链眼里只是一个普通节点
        LinkArmory<RequestParameter, DynamicContext, Response> armory = new LinkArmory<>(
                "抽奖规则总链",
                blacklistChain,          // ← 一整条链作为第一个节点
                StockHandler.INSTANCE,
                TimesHandler.INSTANCE,
                DrawHandler.INSTANCE);

        BusinessLinkedList<RequestParameter, DynamicContext, Response> chain = armory.getLogicLink();
        chain.printLinkList(); // 打印链结构，看看"链中链"长什么样

        // ───── ③ 四个场景 ─────
        scenario("场景1：正常用户 → 黑名单链放行 → 库存/次数放行 → 中奖", "u001", 10, 3, false, chain);
        scenario("场景2：黑名单用户 → 黑名单节点 stop() 短路",          "u002", 10, 3, true, chain);
        scenario("场景3：库存 0 → 库存节点 stop() 短路",                "u003", 0, 3, false, chain);
        scenario("场景4：次数 0 → 次数节点 stop() 短路",                "u004", 10, 0, false, chain);
    }

    private static void scenario(String title, String userId, int stock, int times, boolean blackUser,
                                 BusinessLinkedList<RequestParameter, DynamicContext, Response> chain) throws Exception {
        System.out.println("════════════════════════════════════════════════");
        System.out.println("▶ " + title);

        // 框架内置上下文：KV 风格塞数据，proceed 默认 true（链可以走）
        DynamicContext ctx = new DynamicContext();
        ctx.setValue("stock", stock);
        ctx.setValue("times", times);
        ctx.setValue("blackUser", blackUser);

        Response response = chain.apply(new RequestParameter(userId), ctx);

        System.out.println("◀ 最终结果：" + response + "（proceed=" + ctx.isProceed() + "）");
        System.out.println();
    }
}
