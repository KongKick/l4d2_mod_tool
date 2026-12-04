package net.kick.bis.test.wrench.tree.coupon.leaf;

import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.wrench.structure.tree.StrategyHandler;

/**
 * 叶子节点：老用户 + VIP → 发 VIP 专属券
 */
public class VipCouponHandler implements StrategyHandler<RequestParameter, DynamicContext, Response> {

    public static final VipCouponHandler INSTANCE = new VipCouponHandler();

    private VipCouponHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        System.out.println("【叶子执行】VipCouponHandler → 发放 VIP 专属券");
        return new Response("0000", "领取成功：VIP 专属券");
    }
}
