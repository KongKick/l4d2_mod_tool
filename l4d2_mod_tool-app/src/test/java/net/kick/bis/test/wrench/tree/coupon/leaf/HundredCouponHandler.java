package net.kick.bis.test.wrench.tree.coupon.leaf;

import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.wrench.structure.tree.StrategyHandler;

/**
 * 叶子节点：只实现 StrategyHandler —— 只干活、不再往下路由，是树的最末端。
 *
 * 场景：新用户 + 注册 <= 24 小时 → 发 100 元大额新人券
 */
public class HundredCouponHandler implements StrategyHandler<RequestParameter, DynamicContext, Response> {

    /** 单例：策略无状态，全局一个实例足够 */
    public static final HundredCouponHandler INSTANCE = new HundredCouponHandler();

    private HundredCouponHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        System.out.println("【叶子执行】HundredCouponHandler → 发放 100 元大额新人券");
        return new Response("0000", "领取成功：100 元大额新人券");
    }
}
