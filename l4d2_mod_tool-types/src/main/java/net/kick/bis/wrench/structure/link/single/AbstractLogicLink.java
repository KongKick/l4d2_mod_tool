package net.kick.bis.wrench.structure.link.single;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：单链责任链的节点基类：持有 next 引用并转发调用。
 * 使用方：单链责任链节点（如 domain/download/service/locator 的 AbstractLocateNode）、
 *         app 模块的 wrench 单元测试；多链装配链请用 link.multiple 下的 LinkArmory。
 */

/**
 * 单链责任链节点抽象基类，持有下一节点并提供转发调用的方法。
 */
public abstract class AbstractLogicLink<T,D,R> implements ILogicLink<T,D,R> {

    /** 下一个节点；null 表示当前为链尾 */
    private ILogicLink<T, D, R> next;

    @Override
    public ILogicLink<T, D, R> next() {
        return next;
    }

    /**
     * 设置下一个节点。
     *
     * @param next 下一个节点
     * @return 传入的 next，便于链式追加
     */
    @Override
    public ILogicLink<T, D, R> appendNext(ILogicLink<T, D, R> next) {
        this.next = next;
        return next;
    }

    /**
     * 转发到下一个节点执行；链尾（next 为 null）时会抛 NullPointerException。
     *
     * @param requestParameter 请求参数
     * @param dynamicContext   链路上下文
     * @return 下一节点的处理结果
     * @throws Exception 下一节点执行失败时抛出
     */
    protected R next(T requestParameter,D dynamicContext) throws Exception{
        return next.apply(requestParameter,dynamicContext);
    }
}
