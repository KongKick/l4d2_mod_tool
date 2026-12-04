package net.kick.bis.wrench.structure.link.multiple;


import net.kick.bis.wrench.structure.link.multiple.chain.BusinessLinkedList;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：责任链装配器：按传入顺序把若干处理器串成一条 BusinessLinkedList。
 * 使用方：domain 的 DefaultSkillCreateFactory / DefaultMcpClientFactory 等，用它在构造期组装技能/MCP 创建链路。
 */

/**
 * 责任链装配器，接收链路名称与若干处理器并组装为一条业务链表。
 */
public class LinkArmory<T,D extends DynamicContext,R> {

    // TODO(重构): wrench 责任链框架位于 types 模块（本包及 link/tree 子包），实际只被 domain 的 agent 装配使用，属于编排基础设施而非“通用类型”，建议迁到独立 framework/domain-support 模块。

    /** 装配完成的业务链表，节点顺序与构造参数一致 */
    private final BusinessLinkedList<T,D,R> logicLink;

    /**
     * 装配责任链。
     *
     * @param linkName       链路名称，用于日志与 toString 输出
     * @param logicHandlers  按顺序执行的处理器，可变参数；传入 null 会在构建链表时失败
     */
    public LinkArmory(String linkName, ILogicHandler<T,D,R>... logicHandlers) {
        this.logicLink = new BusinessLinkedList<>(linkName);
        for (ILogicHandler<T, D, R> logicHandler : logicHandlers) {
            logicLink.add(logicHandler);
        }
    }

    /**
     * 获取装配好的业务链表，由调用方触发 apply 执行。
     *
     * @return 业务链表（本身也是 ILogicHandler，可嵌套进其他链）
     */
    public BusinessLinkedList<T,D,R> getLogicLink(){
        return logicLink;
    }
}
