package net.kick.bis.test.wrench.tree.coupon.leaf;

import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.wrench.structure.tree.StrategyHandler;

/**
 * 叶子节点：新用户 + 注册超过 24 小时 → 发 50 元新人券
 */
public class FiftyCouponHandler implements StrategyHandler<RequestParameter, DynamicContext, Response> {

    public static final FiftyCouponHandler INSTANCE = new FiftyCouponHandler();

    private FiftyCouponHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        System.out.println("【叶子执行】FiftyCouponHandler → 发放 50 元新人券");
        return new Response("0000", "领取成功：50 元新人券");
    }
}
