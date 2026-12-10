package net.kick.bis.domain.network.model.valobj;

/*
 * 文件职责：代理连通性测试结果值对象。
 * 所属领域：network（网络访问）。
 * 关键依赖：无。
 * 数据流：NetworkProxyService#test → Controller → 设置页。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一次代理连通性测试的结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkProxyTestResult {

    /** 代理是否可用；目标返回任意 HTTP 状态码都算代理链路可用 */
    private boolean ok;

    /** 请求耗时，毫秒；失败时为 null */
    private Long latencyMs;

    /** 面向用户的结果说明 */
    private String message;
}
