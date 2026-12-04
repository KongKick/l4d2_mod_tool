package net.kick.bis.wrench.structure.tree;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：策略处理器的函数式契约，并提供“空处理”默认实现。
 * 使用方：domain 的 agent 节点（AgentNode、RunnerNode、Loop/Sequential/ParallelAgentNode 的泛型签名）与测试代码。
 */

/**
 * 策略处理器
 */
public interface StrategyHandler<T,D,R> {

    /**
     * 默认策略处理器
     */
    StrategyHandler DEFAULT = (T,D) -> null;

    /**
     * 应用
     * @param requestParameter 请求参数
     * @param dynamicContext 动态上下文
     * @return
     * @throws Exception
     */
    R apply(T requestParameter, D dynamicContext) throws Exception;
}
