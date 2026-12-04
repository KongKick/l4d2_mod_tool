package net.kick.bis.test.wrench.tree.coupon.router;

import net.kick.bis.test.wrench.tree.coupon.leaf.TwentyCouponHandler;
import net.kick.bis.test.wrench.tree.coupon.leaf.VipCouponHandler;
import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.wrench.structure.tree.AbstractMultiThreadStrategyRouter;
import net.kick.bis.wrench.structure.tree.StrategyHandler;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 二级节点（多线程版）：老用户按"是否 VIP"分流。
 *
 * 它继承 AbstractMultiThreadStrategyRouter，不用自己写 apply()：
 *   父类 apply() = 先 multiThread()（异步并行加载数据）再 doApply()（业务处理）。
 *
 * 实际用途：真实业务里，判断 VIP 和查累计消费要调两个远程接口/RPC，
 * 串行要 200ms，并行只要 100ms —— 这就是"异步加载数据的规则树节点"存在的意义。
 */
public class OldUserRouter extends AbstractMultiThreadStrategyRouter<RequestParameter, DynamicContext, Response> {

    public static final OldUserRouter INSTANCE = new OldUserRouter();

    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    private OldUserRouter() {
    }

    /**
     * 第一步：异步多线程加载数据（模拟并行调 2 个 RPC），结果全部写入动态上下文。
     */
    // 注意：重写 multiThread 只能抛出父类声明的三种异步异常（ExecutionException/InterruptedException/TimeoutException），
    // 不能扩大为 throws Exception —— 这是 Java 重写的规则，也是父类这么设计的约束
    @Override
    protected void multiThread(RequestParameter requestParameter, DynamicContext dynamicContext) throws ExecutionException, InterruptedException, TimeoutException {
        System.out.println("【二级路由】OldUserRouter：多线程并行加载 VIP 等级 + 累计消费（模拟 2 个 RPC 同时查）...");

        Future<Boolean> vipFuture = executor.submit(() -> {
            Thread.sleep(100); // 模拟 RPC 耗时
            return simulateQueryVip(requestParameter.userId());
        });
        Future<Long> consumeFuture = executor.submit(() -> {
            Thread.sleep(100); // 模拟 RPC 耗时
            return simulateQueryConsume(requestParameter.userId());
        });

        // 阻塞等待两个异步结果，写入动态上下文
        dynamicContext.setVip(vipFuture.get(2, TimeUnit.SECONDS));
        dynamicContext.setTotalConsumeAmount(consumeFuture.get(2, TimeUnit.SECONDS));

        System.out.println("【二级路由】OldUserRouter：加载完成 vip=" + dynamicContext.isVip()
                + "，累计消费 " + dynamicContext.getTotalConsumeAmount() + " 元");
    }

    /**
     * 第二步：数据已就绪，做业务决策并分流。
     */
    @Override
    protected Response doApply(RequestParameter requestParameter, DynamicContext dynamicContext) throws Exception {
        System.out.println("【二级路由】OldUserRouter：数据已就绪，开始分流...");
        return router(requestParameter, dynamicContext);
    }

    @Override
    public StrategyHandler<RequestParameter, DynamicContext, Response> get(RequestParameter requestParameter, DynamicContext dynamicContext) {
        return dynamicContext.isVip()
                ? VipCouponHandler.INSTANCE
                : TwentyCouponHandler.INSTANCE;
    }

    /** 模拟 RPC：u003 是 VIP */
    private boolean simulateQueryVip(String userId) {
        return "u003".equals(userId);
    }

    /** 模拟 RPC：VIP 消费 12.8 万，普通用户 2600 */
    private long simulateQueryConsume(String userId) {
        return "u003".equals(userId) ? 128000L : 2600L;
    }
}
