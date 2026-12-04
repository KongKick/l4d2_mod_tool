package net.kick.bis.test.wrench.tree.coupon.leaf;

import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.wrench.structure.tree.StrategyHandler;

/**
 * 叶子节点（兜底策略）：被挂在 RootUserRouter 的 defaultStrategyhandler 上。
 *
 * 当根节点 get() 返回 null（识别不了的用户类型）时，
 * AbstractStrategyRouter.router() 会自动执行它 —— 这就是"兜底"的用法。
 */
public class ComfortCouponHandler implements StrategyHandler<RequestParameter, DynamicContext, Response> {

    public static final ComfortCouponHandler INSTANCE = new ComfortCouponHandler();

    private ComfortCouponHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        System.out.println("【叶子执行】ComfortCouponHandler（defaultStrategyhandler 兜底）→ 发放 5 元安慰券");
        return new Response("0000", "用户类型未识别，兜底发放：5 元安慰券");
    }
}
