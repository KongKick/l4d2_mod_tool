package net.kick.bis.test.wrench.tree.coupon.material;

import lombok.Data;

/**
 * D —— 动态上下文（DynamicContext 的含义）
 *
 * 核心用途：树是一层层往下走的，上层节点查出来的"中间数据"放进这里，
 * 下层节点直接从这里取，避免重复查询、也避免把所有参数塞满方法签名。
 *
 * 本案例中的数据流向：
 *   RootUserRouter 写入 registerHours          → NewUserRouter 读取
 *   OldUserRouter  异步写入 vip / consumeAmount → OldUserRouter 自己的决策用
 */
@Data
public class DynamicContext {

    /** 注册距今多少小时（根节点查库后写入） */
    private long registerHours;

    /** 是否 VIP（老用户节点异步查库后写入） */
    private boolean vip;

    /** 累计消费金额（老用户节点异步查库后写入） */
    private long totalConsumeAmount;
}
