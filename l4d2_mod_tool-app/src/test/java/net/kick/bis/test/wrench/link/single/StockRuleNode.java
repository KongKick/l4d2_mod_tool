package net.kick.bis.test.wrench.link.single;

import net.kick.bis.test.wrench.link.material.DynamicContext;
import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;
import net.kick.bis.wrench.structure.link.single.AbstractLogicLink;

/**
 * 节点1：库存规则（single 单链版）
 *
 * 继承 AbstractLogicLink 后自动拥有 next 指针和两个能力：
 *   appendNext() —— 装配时把下一个节点挂到自己身上
 *   next(p, ctx) —— 业务里把请求"传给下一个节点"
 *
 * 节点的两种选择：
 *   ① 拦截：直接 return 结果，链到此为止（库存不足 → 发兜底奖品）
 *   ② 放行：return next(p, ctx)，请求流向下一个节点
 */
public class StockRuleNode extends AbstractLogicLink<RequestParameter, DynamicContext, Response> {

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) throws Exception {
        System.out.println("  [节点1·库存规则] 当前库存 " + dynamicContext.getStock());

        if (dynamicContext.getStock() <= 0) {
            // ① 拦截：不再调用 next()，责任链到此为止
            System.out.println("  [节点1·库存规则] 库存不足 → 拦截！返回兜底奖品");
            return new Response("9001", "库存不足，发放兜底奖品：谢谢参与");
        }

        // ② 放行：把请求交给下一个节点
        System.out.println("  [节点1·库存规则] 库存充足 → 传递给下一个节点");
        return next(requestParameter, dynamicContext);
    }
}
