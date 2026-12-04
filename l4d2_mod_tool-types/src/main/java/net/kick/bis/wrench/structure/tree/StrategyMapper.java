package net.kick.bis.wrench.structure.tree;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：策略选择器契约：根据请求参数与上下文返回具体处理器。
 * 使用方：AbstractStrategyRouter 实现（由其 router 调用），主业务仅测试代码使用。
 */

/**
 * 策略映射器
 */
public interface StrategyMapper<T,D,R> {

    /**
     * 获取执行策略处理器
     * @param requestParameter 请求参数
     * @param dynamicContext 动态上下文
     * @return
     * @throws Exception
     */
    StrategyHandler<T,D,R> get(T requestParameter,D dynamicContext) throws Exception;
}
