package net.kick.bis.wrench.structure.link.multiple.handler;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：多节点责任链的处理器契约：next 表示继续、stop 表示中断并返回结果。
 * 使用方：多链装配链的处理器（agent 的 Skill/MCP 创建服务）；需要固定顺序、节点自持 next 的场景请用 link.single 的 AbstractLogicLink。
 */

import net.kick.bis.wrench.structure.link.multiple.DynamicContext;

/**
 * 责任链处理器接口，next 表示继续执行后续节点，stop 表示中断并返回结果。
 */
public interface ILogicHandler <T,D extends DynamicContext,R>{

    /**
     * 标记继续执行后续节点，本身返回 null。
     *
     * @param requestParameter 请求参数
     * @param dynamicContext   链路上下文（proceed 会被置为 true）
     * @return 恒为 null
     */
    default R next(T requestParameter, D dynamicContext) {
        dynamicContext.setProceed(true);
        return null;
    }

    /**
     * 标记中断并返回处理结果（BusinessLinkedList 检测到 proceed=false 后立即返回）。
     *
     * @param requestParameter 请求参数
     * @param dynamicContext   链路上下文（proceed 会被置为 false）
     * @param result           返回给调用方的结果
     * @return 传入的 result
     */
    default R stop(T requestParameter, D dynamicContext, R result){
        dynamicContext.setProceed(false);
        return result;
    }

    /**
     * 执行当前节点逻辑；返回 next(...) 或 stop(...) 决定是否继续链路。
     *
     * @param requestParameter 请求参数
     * @param dynamicContext   链路上下文
     * @return 节点结果
     * @throws Exception 处理失败时抛出，整条链中断
     */
    R apply(T requestParameter,D dynamicContext) throws Exception;
}
