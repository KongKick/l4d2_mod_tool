package net.kick.bis.test.wrench.tree;

import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.test.wrench.tree.coupon.router.RootUserRouter;

/**
 * 运行入口：直接右键 Run 'CouponSendTest.main()' 即可，无需启动 Spring。
 *
 * ═══════════════════════════════════════════════════════════════
 *  这套代码演示的"责任树"长这样（营销发券场景）：
 *
 *                       RootUserRouter（根：判断新老用户）
 *                      /        |         \
 *              new_user      old_user     其它(unknown)
 *                 /                \             \
 *         NewUserRouter        OldUserRouter    └→ defaultStrategyhandler
 *          (注册时长分流)      (多线程异步加载)        └→ ComfortCouponHandler(5元兜底券)
 *          /          \         /        \
 *    注册<=24h    注册>24h    是VIP     非VIP
 *       /             \        /          \
 *  Hundred      Fifty    VipCoupon   TwentyCoupon
 *  (100元券)    (50元券)   (VIP券)     (20元券)
 * ═══════════════════════════════════════════════════════════════
 *
 * 对照 framework 的 4 个类，各就其位：
 *   StrategyHandler        策略处理器接口 —— "叶子"只实现它，负责干活出结果
 *   StrategyMapper         策略映射器接口 —— "路由"靠它决定下一跳（get 方法）
 *   AbstractStrategyRouter 路由节点基类   —— 既是叶子又是路标：apply 干活，get 指路，router() 负责跳转
 *   AbstractMultiThreadStrategyRouter     —— 增强版路由节点：先异步并行加载数据，再决策
 *
 * 整棵树的调用链只有一个入口：RootUserRouter.INSTANCE.apply(参数, 上下文)
 */
public class CouponSendTest {

    public static void main(String[] args) throws Exception {
        scenario("场景1：新用户 u001，注册 10 小时        → 期望走 [100元券]",
                new RequestParameter("u001", "new_user"));

        scenario("场景2：新用户 u002，注册 72 小时        → 期望走 [50元券]",
                new RequestParameter("u002", "new_user"));

        scenario("场景3：老用户 u003（VIP），多线程加载    → 期望走 [VIP券]",
                new RequestParameter("u003", "old_user"));

        scenario("场景4：老用户 u004（普通），多线程加载   → 期望走 [20元券]",
                new RequestParameter("u004", "old_user"));

        scenario("场景5：u005 类型未知(black_user)        → 期望走 [defaultStrategyhandler 兜底 5元券]",
                new RequestParameter("u005", "black_user"));
    }

    /**
     * 每次请求 = 新建一个 DynamicContext + 从根节点进入。
     * 一次请求走一条"从根到叶"的路径，这正是"树"的含义。
     */
    private static void scenario(String title, RequestParameter requestParameter) throws Exception {
        System.out.println("════════════════════════════════════════════════════════");
        System.out.println("▶ " + title);

        Response response = RootUserRouter.INSTANCE.apply(requestParameter, new DynamicContext());

        System.out.println("◀ 最终结果：" + response);
        System.out.println();
    }
}
