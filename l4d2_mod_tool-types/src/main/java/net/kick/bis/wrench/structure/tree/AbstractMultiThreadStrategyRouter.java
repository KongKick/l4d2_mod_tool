package net.kick.bis.wrench.structure.tree;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：策略路由模板：先做多线程数据加载，再做业务处理（doApply）。
 * 使用方：仅 app 模块测试代码（test/wrench/tree 的 OldUserRouter）使用，主业务未使用。
 */

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

/**
 * 多线程异步加载策略路由
 */
public abstract class AbstractMultiThreadStrategyRouter<T,D,R> extends AbstractStrategyRouter<T,D,R> {
    /**
     * 先异步多线程准备数据，再执行 doApply。
     *
     * @param requestParameter 请求参数
     * @param dynamicContext   动态上下文
     * @return 业务处理结果
     * @throws Exception 加载或处理失败时抛出
     */
    @Override
    public R apply(T requestParameter, D dynamicContext) throws Exception {
        multiThread(requestParameter,dynamicContext);//异步多线程加载数据
        return doApply(requestParameter, dynamicContext);//处理任务
    }

    /**
     * 多线程加载数据
     * @param requestParameter
     * @param dynamicContext
     * @throws ExecutionException
     * @throws InterruptedException
     * @throws TimeoutException
     */
    protected abstract void multiThread(T requestParameter,D dynamicContext) throws ExecutionException, InterruptedException, TimeoutException;

    /**
     * 业务流程处理
     * @param requestParameter
     * @param dynamicContext
     * @return
     * @throws Exception
     */
    protected abstract R doApply(T requestParameter,D dynamicContext) throws Exception;
}
