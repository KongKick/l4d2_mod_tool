package net.kick.bis.wrench.structure.link.single;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：单链责任链的装配契约（获取/追加下一节点）。
 * 使用方：ILogicLink 继承，AbstractLogicLink 实现；生产为 domain/download/service/locator 的定位链装配。
 */

/**
 * 责任链装配接口
 * @param <T>
 * @param <D>
 * @param <R>
 */
public interface ILogicChainArmory<T,D,R> {

    /**
     * 下一个责任链
     * @return
     */
    ILogicLink<T,D,R> next();

    /**
     * 添加下一个责任链
     * @param next
     * @return
     */
    ILogicLink<T,D,R> appendNext(ILogicLink<T,D,R> next);
}
