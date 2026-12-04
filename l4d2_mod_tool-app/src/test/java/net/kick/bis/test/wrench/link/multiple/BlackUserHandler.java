package net.kick.bis.test.wrench.link.multiple;

import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;

/**
 * 节点：黑名单拦截（multiple 链表版 · 优化后写法）
 *
 * 优化后的节点语义（ILogicHandler 新增的两个 default 方法）：
 *   return next(p, ctx)              → 放行：proceed=true，链表继续走下一个节点
 *   return stop(p, ctx, result)      → 拦截：proceed=false，链表循环立即终止并返回 result
 *
 * 与旧版（返回 null 表示放行）相比：意图写在明面上，看节点代码就知道它放行还是拦截。
 *
 * 另外注意：泛型 D 现在被约束为框架的 DynamicContext（KV 风格），
 * 中间数据统一 setValue/getValue 存取，业务不用再自定义上下文类。
 */
public class BlackUserHandler implements ILogicHandler<RequestParameter, DynamicContext, Response> {

    public static final BlackUserHandler INSTANCE = new BlackUserHandler();

    private BlackUserHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        boolean blackUser = dynamicContext.getValue("blackUser"); // KV 取值，自动拆箱
        System.out.println("  [节点·黑名单] 用户 " + requestParameter.userId()
                + (blackUser ? " 命中黑名单 → stop() 拦截！" : " 非黑名单 → next() 放行"));

        if (blackUser) {
            return stop(requestParameter, dynamicContext,
                    new Response("9003", "黑名单用户禁止参与抽奖"));
        }
        return next(requestParameter, dynamicContext);
    }

    /** 仅供 printLinkList() 打印链结构时好看 */
    @Override
    public String toString() {
        return "黑名单拦截";
    }
}
