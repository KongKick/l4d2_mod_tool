package net.kick.bis.test.wrench.link.single;

import net.kick.bis.test.wrench.link.material.DynamicContext;
import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;
import net.kick.bis.wrench.structure.link.single.AbstractLogicLink;

/**
 * 节点2：抽奖次数规则（single 单链版）
 */
public class TimesRuleNode extends AbstractLogicLink<RequestParameter, DynamicContext, Response> {

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) throws Exception {
        System.out.println("  [节点2·次数规则] 剩余次数 " + dynamicContext.getTimes());

        if (dynamicContext.getTimes() <= 0) {
            System.out.println("  [节点2·次数规则] 次数不足 → 拦截！");
            return new Response("9002", "抽奖次数已用完");
        }

        System.out.println("  [节点2·次数规则] 次数充足 → 传递给下一个节点");
        return next(requestParameter, dynamicContext);
    }
}
