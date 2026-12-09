package net.kick.bis.domain.workshop.model.valobj;

/*
 * 文件职责：工坊图片代理读取到的二进制结果。
 * 所属领域：workshop。
 * 关键依赖：无。
 * 数据流：IHttpStreamClient 读取 Steam 图片 → 本对象 → trigger 层直接写入 HTTP 响应。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一张已加载完成的工坊图片。
 *
 * <p>图片体积受服务层上限保护；contentType 已校验为 image/*。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopImage {

    /** 图片二进制 */
    private byte[] data;

    /** 响应 Content-Type，例如 image/jpeg */
    private String contentType;
}
