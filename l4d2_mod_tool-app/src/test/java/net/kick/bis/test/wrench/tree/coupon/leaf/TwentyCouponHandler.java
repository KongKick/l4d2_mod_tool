package net.kick.bis.test.wrench.tree.coupon.leaf;

import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.wrench.structure.tree.StrategyHandler;

/**
 * 叶子节点：老用户 + 非VIP → 发 20 元普通券
 */
public class TwentyCouponHandler implements StrategyHandler<RequestParameter, DynamicContext, Response> {

    public static final TwentyCouponHandler INSTANCE = new TwentyCouponHandler();

    private TwentyCouponHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        System.out.println("【叶子执行】TwentyCouponHandler → 发放 20 元普通券");
        return new Response("0000", "领取成功：20 元普通券");
    }
}
