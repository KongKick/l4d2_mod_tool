package net.kick.bis.wrench.structure.tree;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：策略路由基类：根据 StrategyMapper#get 选择处理器，未命中时走默认处理器。
 * 使用方：app 模块测试代码（test/wrench/tree 下 RootUserRouter / NewUserRouter）与 AbstractMultiThreadStrategyRouter。
 */

import java.util.Objects;

/**
 * 抽象策略路由类
 */
public abstract class AbstractStrategyRouter<T,D,R> implements StrategyHandler<T,D,R>,StrategyMapper<T,D,R> {

    /**
     * 默认策略处理器
     */
    protected StrategyHandler<T,D,R> defaultStrategyhandler = StrategyHandler.DEFAULT;

    public StrategyHandler<T, D, R> getDefaultStrategyhandler() {
        return defaultStrategyhandler;
    }

    public void setDefaultStrategyhandler(StrategyHandler<T, D, R> defaultStrategyhandler) {
        this.defaultStrategyhandler = defaultStrategyhandler;
    }

    /**
     * 路由
     * @param requestParameter 请求参数
     * @param dynamicContext 动态上下文
     * @return
     * @throws Exception
     */
    public R router(T requestParameter,D dynamicContext) throws Exception{
        StrategyHandler<T, D, R> strategyHandler = get(requestParameter, dynamicContext);

        if (Objects.nonNull(strategyHandler)) return strategyHandler.apply(requestParameter, dynamicContext);

        return defaultStrategyhandler.apply(requestParameter, dynamicContext);
    }
}
