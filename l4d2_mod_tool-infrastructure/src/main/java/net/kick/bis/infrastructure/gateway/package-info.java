/**
 * 定义http、rpc接口，调用外部。在 adapter 中调用这部分内容。
 *
 * 层次：基础设施层（l4d2_mod_tool-infrastructure）—— 外部网关包。
 * 职责：封装对第三方 HTTP/RPC 服务的调用（如 Steam 创意工坊、AI 平台），由 adapter 调用。
 * 现状：本包仅有 package-info，没有网关实现；实际网络调用散落在 domain 的 workshop.service / server.service（WorkshopService 抓取页面、
 *      ServerRegistryService 发 A2S UDP 包、WorkshopDownloadService 直接 JDK HttpClient 下载）。
 */
package net.kick.bis.infrastructure.gateway;
