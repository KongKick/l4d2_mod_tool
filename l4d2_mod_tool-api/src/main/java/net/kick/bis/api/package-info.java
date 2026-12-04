/**
 * 定义api接口
 *
 * 层次：API 契约层（l4d2_mod_tool-api）。
 * 内容：对外接口 IAgentService、统一响应体 response.Response、以及 dto 包下的全部请求/响应对象。
 * 依赖：仅 spring-webmvc（ResponseBodyEmitter、HTTP 相关）与 jakarta.validation-api，不依赖 domain / infrastructure。
 * 使用方：trigger 层 Controller 实现/调用本层接口，前端按 DTO 字段解析 JSON。
 */
package net.kick.bis.api;
