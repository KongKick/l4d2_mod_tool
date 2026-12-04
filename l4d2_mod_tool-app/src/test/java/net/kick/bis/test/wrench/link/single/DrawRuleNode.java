package net.kick.bis.test.wrench.link.single;

import net.kick.bis.test.wrench.link.material.DynamicContext;
import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;
import net.kick.bis.wrench.structure.link.single.AbstractLogicLink;

/**
 * 节点3：执行抽奖（single 单链版 · 链尾）
 *
 * 尾节点不再调用 next()，直接给出最终结果 —— 链的自然终点。
 */
public class DrawRuleNode extends AbstractLogicLink<RequestParameter, DynamicContext, Response> {

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) throws Exception {
        System.out.println("  [节点3·执行抽奖] 前置规则全部通过，执行抽奖！");
        return new Response("0000", "抽奖成功：获得 100 积分");
    }
}
