package net.kick.bis.domain.network.service;

/*
 * 文件职责：Steam CDN 优选 IP 加速的领域服务契约，供设置页、图片代理与下载模块调用。
 * 所属领域：network（Steam CDN 网络加速）。
 * 关键依赖：NetworkAccelerationStatus / NetworkAccelerationSettings。
 * 数据流：设置页读写状态；下载/图片按 URL 查询当前应使用的 IP。
 */

import net.kick.bis.domain.network.model.valobj.NetworkAccelerationSettings;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationStatus;

/**
 * Steam CDN 优选 IP 加速服务。
 *
 * <p>生命周期：Spring 单例；内部维护当前 IP、候选列表与后台测速任务。
 * 线程安全：实现必须允许并发读取状态，并保证同一时间只跑一个有效优选流程。
 */
public interface INetworkAccelerationService {

    /**
     * 读取当前状态快照。
     *
     * @return 开关、模式、当前 IP、候选列表与测速状态；不会返回 null
     */
    NetworkAccelerationStatus status();

    /**
     * 保存设置并按需触发后台优选。
     *
     * @param settings 新设置；null 抛 IllegalArgumentException
     * @return 保存后的状态快照
     * @throws IllegalArgumentException 手动模式缺少 IP 或 IP 格式非法
     */
    NetworkAccelerationStatus save(NetworkAccelerationSettings settings);

    /**
     * 手动触发一次自动测速；仅自动模式可用。
     *
     * @return 触发后的状态快照（selecting=true）
     * @throws IllegalStateException 未开启加速或处于手动模式
     */
    NetworkAccelerationStatus refresh();

    /**
     * 查询某个 URL 是否应使用优选 IP，以及应使用哪个 IP。
     *
     * @param url 目标 URL
     * @return 命中 Steam CDN 且加速开启时返回当前 IP，否则返回 null
     */
    String preferredIpFor(String url);
}
