package net.kick.bis.test.wrench.link.multiple;

import net.kick.bis.test.wrench.link.material.RequestParameter;
import net.kick.bis.test.wrench.link.material.Response;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;

/**
 * 节点：执行抽奖（multiple 链表版 · 链尾）
 *
 * ★ 新语义下的关键规则：只要"出最终结果"，就必须调 stop() —— 链尾也不例外！
 *   如果这里直接 return new Response(...)，BusinessLinkedList.apply() 的循环
 *   会因为 proceed 仍为 true 而继续走完，最后 return null 把结果静默丢弃。
 *   stop() 会把 proceed 置为 false，循环器检测到后立即返回这个结果。
 */
public class DrawHandler implements ILogicHandler<RequestParameter, DynamicContext, Response> {

    public static final DrawHandler INSTANCE = new DrawHandler();

    private DrawHandler() {
    }

    @Override
    public Response apply(RequestParameter requestParameter, DynamicContext dynamicContext) {
        System.out.println("  [节点·抽奖] 前置规则全部放行，执行抽奖！");
        return stop(requestParameter, dynamicContext, new Response("0000", "抽奖成功：获得 100 积分"));
    }

    @Override
    public String toString() {
        return "执行抽奖";
    }
}
