package net.kick.bis.wrench.structure.link.single;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：单链责任链节点契约（一个节点处理完显式调用下一个）。
 * 使用方：AbstractLogicLink 实现；生产为 domain/download/service/locator，另有 app 模块的 wrench 单元测试。
 */

/**
 * 责任链中的单个处理节点：接收请求参数与动态上下文，返回处理结果。
 *
 * @param <T> 请求参数类型
 * @param <D> 动态上下文类型
 * @param <R> 处理结果类型
 */
public interface ILogicLink<T,D,R> extends ILogicChainArmory<T,D,R>{

    /**
     * 执行当前节点的处理逻辑。
     *
     * @param requestParameter 请求参数
     * @param dynamicContext   链路上下文
     * @return 处理结果
     * @throws Exception 处理失败时抛出，由链路决定是否中断
     */
    R apply(T requestParameter,D dynamicContext) throws Exception;
}
