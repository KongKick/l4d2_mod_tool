package net.kick.bis.domain.network.service;

/*
 * 文件职责：全局 HTTP 代理的领域服务契约。
 * 所属领域：network（网络访问）。
 * 关键依赖：NetworkProxySettings / NetworkProxyTestResult。
 * 数据流：设置页读写；更新、工坊、图片与下载客户端通过 ProxySelector 动态取代理。
 */

import net.kick.bis.domain.network.model.valobj.NetworkProxySettings;
import net.kick.bis.domain.network.model.valobj.NetworkProxyTestResult;

import java.net.ProxySelector;

/**
 * 全局 HTTP 代理服务。
 *
 * <p>实现必须缓存设置，避免每个出站请求都读取一次 SQLite；保存设置时同步刷新缓存。
 */
public interface INetworkProxyService {

    /**
     * 读取当前代理设置。
     *
     * @return 当前设置；未配置时返回关闭状态与默认地址，不会返回 null
     */
    NetworkProxySettings settings();

    /**
     * 保存代理设置。
     *
     * @param settings 新设置；null 抛 IllegalArgumentException
     * @return 规范化后的设置
     * @throws IllegalArgumentException 主机或端口非法
     */
    NetworkProxySettings save(NetworkProxySettings settings);

    /**
     * 动态代理选择器：每次选择时读取当前缓存设置，因此切换代理后无需重建 JDK HttpClient。
     *
     * <p>本机回环地址返回直连，避免把本地服务（例如本地 AI 翻译接口）送进代理。
     *
     * @return 可长期复用的 ProxySelector
     */
    ProxySelector proxySelector();

    /**
     * 用候选设置发起一次 HTTPS 请求，验证代理是否能连通。
     *
     * @param settings 待测试设置；null 使用当前设置
     * @return 测试结果；不会抛异常
     */
    NetworkProxyTestResult test(NetworkProxySettings settings);
}
