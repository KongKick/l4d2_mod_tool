package net.kick.bis.test.wrench.tree.coupon.router;

import net.kick.bis.test.wrench.tree.coupon.leaf.FiftyCouponHandler;
import net.kick.bis.test.wrench.tree.coupon.leaf.HundredCouponHandler;
import net.kick.bis.test.wrench.tree.coupon.material.DynamicContext;
import net.kick.bis.test.wrench.tree.coupon.material.RequestParameter;
import net.kick.bis.test.wrench.tree.coupon.material.Response;
import net.kick.bis.wrench.structure.tree.AbstractStrategyRouter;
import net.kick.bis.wrench.structure.tree.StrategyHandler;

/**
 * 二级节点：新用户继续按"注册时长"分流。
 *
 * 注意它从动态上下文里读数据做决策 —— 那是根节点查好放进去的，
 * 这就是 DynamicContext（D）"跨层传递中间数据"的用法。
 */
public class NewUserRouter extends AbstractStrategyRouter<RequestParameter, DynamicContext, Response> {

    public static final NewUserRouter INSTANCE = new NewUserRouter();

    private NewUserRouter() {
    }

    // 注意：apply 必须 throws Exception —— 因为父类 router() 声明抛出异常（StrategyHandler.apply 的契约）
    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) throws Exception {
        System.out.println("【二级路由】NewUserRouter：新用户，注册 " + dynamicContext.getRegisterHours() + " 小时，开始分流...");
        return router(requestParameter, dynamicContext);
    }

    @Override
    public StrategyHandler<RequestParameter, DynamicContext, Response> get(RequestParameter requestParameter, DynamicContext dynamicContext) {
        // 读根节点写入的数据做决策：24 小时内注册的算"冲动型新用户"，给大额券
        if (dynamicContext.getRegisterHours() <= 24) {
            return HundredCouponHandler.INSTANCE;
        }
        return FiftyCouponHandler.INSTANCE;
    }
}
