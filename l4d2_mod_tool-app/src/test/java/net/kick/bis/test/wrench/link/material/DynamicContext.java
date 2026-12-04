package net.kick.bis.test.wrench.link.material;

import lombok.Data;

/**
 * D —— 业务自定义动态上下文（single 单链版使用）
 *
 * 注意：multiple 链表版已经升级为"框架内置上下文"
 * （net.kick.bis.wrench.structure.link.multiple.DynamicContext，KV 风格 + proceed 标志），
 * 它要求泛型 D 必须继承框架类；而 single 版对 D 没有任何约束，
 * 所以这里演示"业务自己定义上下文类"的用法 —— 两种风格都常见。
 */
@Data
public class DynamicContext {

    /** 奖品剩余库存 */
    private int stock;

    /** 用户剩余抽奖次数 */
    private int times;

    /** 是否黑名单用户 */
    private boolean blackUser;
}
