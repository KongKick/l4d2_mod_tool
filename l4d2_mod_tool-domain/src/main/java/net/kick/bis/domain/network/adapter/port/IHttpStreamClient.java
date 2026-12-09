package net.kick.bis.domain.network.adapter.port;

/*
 * 文件职责：带「指定拨号 IP」能力的 HTTP 流式读取端口，隔离 domain 与具体 HTTP 客户端实现。
 * 所属领域：network（Steam CDN 网络加速），同时被 download / workshop 复用。
 * 关键依赖：java.net.http 之外的 HTTP 客户端由 infrastructure 实现；domain 只看到 URL、IP 与流。
 * 数据流：调用方传入 URL + 可选优选 IP → infrastructure 解析目标 IP（保留 Host/SNI）→ 返回状态、长度、类型与响应流。
 */

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;

/**
 * HTTP 流式读取端口。
 *
 * <p>实现必须保证：preferredIp 只替换目标主机在 Steam CDN 域名上的 DNS 解析结果，
 * 请求 URI 的 Host、TLS SNI 与证书校验仍按原域名执行。
 */
public interface IHttpStreamClient {

    /**
     * 发起 GET 并返回流式响应。
     *
     * @param url                    http(s) 地址
     * @param preferredIp            优选 IP；空表示按系统 DNS 解析
     * @param rangeHeader            Range 请求头，可空；测速时使用
     * @param responseTimeoutSeconds 响应超时秒数，必须大于 0
     * @return 流式响应；调用方必须关闭，关闭时会释放底层连接
     * @throws IOException 连接、TLS、超时或读取失败
     */
    HttpStreamResponse get(String url, String preferredIp, String rangeHeader, int responseTimeoutSeconds)
            throws IOException;

    /**
     * 不带 Range 的便捷 GET，默认响应超时 30 秒。
     */
    default HttpStreamResponse get(String url, String preferredIp) throws IOException {
        return get(url, preferredIp, null, 30);
    }

    /**
     * 释放指定 IP 对应的连接池；测速结束后调用，避免为每个候选 IP 长期保留连接。
     *
     * @param preferredIp 优选 IP；空表示直连连接池
     */
    default void release(String preferredIp) {
    }

    /**
     * 一次流式响应。
     *
     * @param statusCode     HTTP 状态码
     * @param contentLength  Content-Length；未知时为 0
     * @param contentType    响应 Content-Type，可能为空
     * @param body           响应体，关闭时释放连接
     */
    record HttpStreamResponse(int statusCode, long contentLength, String contentType, InputStream body)
            implements Closeable {

        @Override
        public void close() throws IOException {
            body.close();
        }
    }
}
