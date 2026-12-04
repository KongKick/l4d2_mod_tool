package net.kick.bis.wrench.structure.link.multiple.chain;



import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：有序执行链上各处理器，并在处理器置 proceed=false 时立即中断。
 * 使用方：LinkArmory 构造/持有，domain 的 agent 装配流程调用其 apply。
 */

/**
 * 业务责任链，按顺序执行链上各处理器，处理器可通过上下文标记中断后续执行。
 */
public class BusinessLinkedList<T,D extends DynamicContext,R> extends SimpleLinkedList<ILogicHandler<T,D,R>> implements ILogicHandler<T, D, R> {

    /**
     * 创建匿名链路（名称由父类生成 Link_随机 UUID）。
     */
    public BusinessLinkedList() {
    }

    /**
     * 创建具名链路。
     *
     * @param name 链路名称
     */
    public BusinessLinkedList(String name) {
        super(name);
    }

    /**
     * 从 head 起依次执行每个处理器，遇到 proceed=false 立刻返回该节点结果。
     *
     * @param requestParameter 请求参数
     * @param dynamicContext   链路上下文
     * @return 中断节点的返回值；全部执行完毕且未中断时返回 null
     * @throws Exception 任一处理器抛出的异常会直接向上传播，后续节点不再执行
     */
    @Override
    public R apply(T requestParameter, D dynamicContext) throws Exception{
        Node<ILogicHandler<T, D, R>> current = this.head;
        for (int i = 0; i < size; i++) {
            ILogicHandler<T, D, R> logicHandler = current.element;
            R apply = logicHandler.apply(requestParameter, dynamicContext);
            if (!dynamicContext.isProceed()) return apply;

            current = current.next;
        }
        return null;
    }
}
