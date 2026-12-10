package net.kick.bis.domain.workshop.adapter.port;

/*
 * 文件职责：工坊 API 的 HTTP 端口，隔离 domain 与具体 HTTP 客户端 / DNS 解析实现。
 * 所属层：领域端口（domain.workshop.adapter.port）。
 * 关键依赖：无；由 infrastructure 层用 Apache HttpClient 5 实现。
 * 数据流：两个工坊数据源 → 本端口 → 按用户选择的工坊 DNS 解析域名 → 返回状态码与响应文本。
 */

import java.io.IOException;

/**
 * 工坊 API HTTP 端口。
 *
 * <p>实现必须支持按“设置中的工坊 DNS”解析目标域名，同时保留请求 URL 的 Host、TLS SNI 与证书校验；
 * 该端口只服务工坊列表、详情与链接解析，不用于图片或 Mod 文件下载。
 */
public interface IWorkshopHttpClient {

    /**
     * 发起 JSON GET 请求。
     *
     * @param url 完整 http(s) 地址
     * @return 状态码与 UTF-8 响应文本
     * @throws IOException 连接、DNS、TLS、超时或读取失败
     */
    Response get(String url) throws IOException;

    /**
     * 发起 JSON POST 请求。
     *
     * @param url      完整 http(s) 地址
     * @param jsonBody JSON 请求体
     * @return 状态码与 UTF-8 响应文本
     * @throws IOException 连接、DNS、TLS、超时或读取失败
     */
    Response postJson(String url, String jsonBody) throws IOException;

    /**
     * 一次工坊 API 响应。
     *
     * @param statusCode HTTP 状态码
     * @param body       UTF-8 响应文本，可能为空
     */
    record Response(int statusCode, String body) {
    }
}
