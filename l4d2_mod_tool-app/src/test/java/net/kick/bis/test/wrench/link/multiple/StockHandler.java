package net.kick.bis.test.wrench.link.multiple;

import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;

/**
 * 节点：库存规则（multiple 链表版 · 优化后写法）
 *
 * 演示两点：
 *   ① next() / stop() 显式表达放行与拦截
 *   ② 上游节点把"扣减后的数据"写回上下文（setValue），下游节点直接用
 */
public class StockHandler implements ILogicHandler<RequestParameter, DynamicContext, Response> {

    public static final StockHandler INSTANCE = new StockHandler();

    private StockHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        int stock = dynamicContext.getValue("stock");
        System.out.println("  [节点·库存] 当前库存 " + stock);

        if (stock <= 0) {
            System.out.println("  [节点·库存] 库存不足 → stop() 拦截！");
            return stop(requestParameter, dynamicContext,
                    new Response("9001", "库存不足，发放兜底奖品：谢谢参与"));
        }

        // 模拟"锁定一个库存名额"，写回上下文给下游节点用
        dynamicContext.setValue("stock", stock - 1);
        System.out.println("  [节点·库存] 锁定 1 个名额，剩余 " + dynamicContext.getValue("stock") + " → next() 放行");
        return next(requestParameter, dynamicContext);
    }

    @Override
    public String toString() {
        return "库存规则";
    }
}
