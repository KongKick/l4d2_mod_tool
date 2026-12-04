package net.kick.bis.wrench.structure.link.multiple;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 业务编排框架（wrench）。
 * 职责：多节点责任链的共享上下文：保存链上数据与“是否继续执行”开关。
 * 使用方：domain 的 agent 装配链路（SkillCreateService、McpCreateClientService 等）与 app 模块的 wrench 单元测试。
 */

import java.util.HashMap;
import java.util.Map;

/**
 * 责任链执行上下文，保存链路共享数据与是否继续执行的标记。
 */
public class DynamicContext {
    /** 是否继续执行后续节点：true 继续，false 由当前节点中断整条链 */
    private boolean proceed;

    /**
     * 创建上下文，默认继续执行（proceed = true）。
     */
    public DynamicContext() {
        this.proceed = true;
    }

    /** 链上共享数据容器，键为字符串、值为任意对象；非线程安全 */
    private Map<String, Object> dataObjects = new HashMap<>();

    /**
     * 写入链上共享数据。
     *
     * @param key   数据键
     * @param value 数据值，可为 null
     * @param <T>   值类型
     */
    public <T> void setValue(String key, T value) {
        dataObjects.put(key, value);
    }

    /**
     * 读取链上共享数据；键不存在时返回 null。
     * 注意：返回值直接强转为调用方推断的类型，类型不匹配会在调用处抛 ClassCastException。
     *
     * @param key 数据键
     * @param <T> 期望的值类型
     * @return 数据值或 null
     */
    public <T> T getValue(String key) {
        return (T) dataObjects.get(key);
    }

    /**
     * 当前链是否应继续执行。
     *
     * @return true 继续 / false 已中断
     */
    public boolean isProceed() {
        return proceed;
    }

    /**
     * 设置链路是否继续执行（ILogicHandler#stop 会置为 false）。
     *
     * @param proceed true 继续 / false 中断
     */
    public void setProceed(boolean proceed) {
        this.proceed = proceed;
    }
}
