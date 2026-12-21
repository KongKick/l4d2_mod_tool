package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊图片代理读取契约，隔离 Controller 与具体 HTTP 实现。
 * 所属领域：workshop。
 * 关键依赖：WorkshopImage。
 * 数据流：前端 <img> → /api/v1/workshop/image?url= → 本服务 → Steam 优选 IP / ZHR 直连转发。
 */

import net.kick.bis.domain.workshop.model.valobj.WorkshopImage;

/**
 * 工坊图片代理服务。
 */
public interface IWorkshopImageService {

    /**
     * 读取一张工坊图片。
     *
     * @param url 图片地址；Steam 图片走优选 IP，ZHR 加速器图片走带 Referer 的直连转发
     * @return 图片二进制与 Content-Type
     * @throws IllegalArgumentException URL 为空、协议或域名不合法
     * @throws net.kick.bis.types.exception.AppException 上游非 200、不是图片或读取失败（0007）
     */
    WorkshopImage load(String url);

    /**
     * 读取一张工坊图片，供下载后的本地封面缓存使用。
     *
     * <p>与前端代理不同，缓存允许读取更大的原图（上限 64MB），
     * 由调用方缩放压缩后再落盘，避免高分辨率封面被代理上限（普通图片 12MB、GIF 动图 32MB）误拒。
     *
     * @param url 图片地址；域名与协议限制与 {@link #load(String)} 一致
     * @return 图片二进制与 Content-Type
     * @throws IllegalArgumentException URL 为空、协议或域名不合法
     * @throws net.kick.bis.types.exception.AppException 上游非 200、不是图片或读取失败（0007）
     */
    WorkshopImage loadForCache(String url);
}
