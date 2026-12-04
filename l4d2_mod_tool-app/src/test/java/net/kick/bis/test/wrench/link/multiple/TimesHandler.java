package net.kick.bis.test.wrench.link.multiple;

import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;

/**
 * 节点：抽奖次数规则（multiple 链表版 · 优化后写法）
 */
public class TimesHandler implements ILogicHandler<RequestParameter, DynamicContext, Response> {

    public static final TimesHandler INSTANCE = new TimesHandler();

    private TimesHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        int times = dynamicContext.getValue("times");
        System.out.println("  [节点·次数] 剩余次数 " + times);

        if (times <= 0) {
            System.out.println("  [节点·次数] 次数不足 → stop() 拦截！");
            return stop(requestParameter, dynamicContext,
                    new Response("9002", "抽奖次数已用完"));
        }

        // 扣减一次抽奖机会，写回上下文
        dynamicContext.setValue("times", times - 1);
        System.out.println("  [节点·次数] 扣减 1 次，剩余 " + dynamicContext.getValue("times") + " → next() 放行");
        return next(requestParameter, dynamicContext);
    }

    @Override
    public String toString() {
        return "次数规则";
    }
}
