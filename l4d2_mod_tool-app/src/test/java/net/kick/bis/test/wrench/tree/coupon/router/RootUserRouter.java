package net.kick.bis.test.wrench.tree.coupon.router;

import net.kick.bis.test.wrench.tree.coupon.leaf.ComfortCouponHandler;
import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.wrench.structure.tree.AbstractStrategyRouter;
import net.kick.bis.wrench.structure.tree.StrategyHandler;

/**
 * 根节点（树的入口）：判断新老用户，然后分流。
 *
 * 一个路由节点 = AbstractStrategyRouter 的子类，必须实现两个方法：
 *   ① apply() —— StrategyHandler 接口的方法：本节点的"动作"。
 *                路由节点一般不直接出结果，而是做完前置工作后调 router() 继续往下走。
 *   ② get()   —— StrategyMapper 接口的方法：本节点的"决策"，返回下一跳是谁。
 *                返回 null 时不报错，而是落到 defaultStrategyhandler（兜底）。
 *
 * 注意：AbstractStrategyRouter 同时实现了 StrategyHandler，所以"路由节点本身也是一个策略处理器"，
 *      叶子节点和路由节点长得一模一样，这就是整棵树能无限嵌套的原因。
 */
public class RootUserRouter extends AbstractStrategyRouter<RequestParameter, DynamicContext, Response> {

    /** 单例：整棵树的唯一入口 */
    public static final RootUserRouter INSTANCE = new RootUserRouter();

    private RootUserRouter() {
        // 设置兜底策略：当 get() 返回 null（识别不了的用户类型）时，路由器会自动走它。
        // 如果不设置，默认是 StrategyHandler.DEFAULT，apply 后返回 null（什么也不做）。
        setDefaultStrategyhandler(ComfortCouponHandler.INSTANCE);
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) throws Exception {
        System.out.println("【根路由】RootUserRouter：受理用户 " + requestParameter.userId() + " 的领券请求");

        // 前置工作：查一次注册时长，写入动态上下文，供下层 NewUserRouter 使用（这就是 D 的价值）
        dynamicContext.setRegisterHours(simulateQueryRegisterHours(requestParameter.userId()));
        System.out.println("【根路由】RootUserRouter：查得注册时长 " + dynamicContext.getRegisterHours() + " 小时，开始分流...");

        // 核心：router() = get() 拿到下一跳 → 下一跳.apply()。找不到就走兜底。
        return router(requestParameter, dynamicContext);
    }

    @Override
    public StrategyHandler<RequestParameter, DynamicContext, Response> get(RequestParameter requestParameter, DynamicContext dynamicContext) {
        switch (requestParameter.userType()) {
            case "new_user":
                return NewUserRouter.INSTANCE; // 走"新用户"分支
            case "old_user":
                return OldUserRouter.INSTANCE; // 走"老用户"分支
            default:
                return null; // 返回 null → 触发 defaultStrategyhandler 兜底
        }
    }

    /** 模拟查库：u001 注册 10 小时，其它用户注册 72 小时 */
    private long simulateQueryRegisterHours(String userId) {
        return "u001".equals(userId) ? 10L : 72L;
    }
}
