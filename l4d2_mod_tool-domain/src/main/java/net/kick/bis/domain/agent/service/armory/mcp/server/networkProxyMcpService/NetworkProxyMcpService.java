package net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 INetworkProxyService（全局 HTTP 代理：读取、保存、连通性测试）包装成 AI 可调用的 @Tool 方法。
 * 说明：proxySelector() 是给各 HTTP 客户端用的内部接线，不暴露给模型。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 networkProxyMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService.converter.NetworkProxyMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService.valobj.McpNetworkProxySettings;
import net.kick.bis.domain.agent.service.armory.mcp.server.networkProxyMcpService.valobj.McpNetworkProxyTestResult;
import net.kick.bis.domain.network.model.valobj.NetworkProxySettings;
import net.kick.bis.domain.network.model.valobj.NetworkProxyTestResult;
import net.kick.bis.domain.network.service.INetworkProxyService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

/**
 * 网络代理类本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "网络代理", summary = "查询、测试并保存网络代理设置")
@Service
@RequiredArgsConstructor
public class NetworkProxyMcpService {

    private final INetworkProxyService networkProxyService;

    /**
     * 查询当前代理设置。
     */
    @Tool(name = "getNetworkProxySettings",
            description = "查询全局 HTTP 代理设置：是否启用、代理主机与端口（未配置时默认 127.0.0.1:7890 且关闭）。"
                    + "代理对工坊访问、图片代理、下载、更新与翻译等出站请求生效，本机回环地址始终直连。"
                    + "用户问『代理开了吗』『代理地址是什么』时调用。")
    public McpNetworkProxySettings getNetworkProxySettings() {
        NetworkProxySettings settings = networkProxyService.settings();
        log.info("[Tool] getNetworkProxySettings enabled={}, host={}, port={}",
                settings == null ? null : settings.isEnabled(),
                settings == null ? null : settings.getHost(),
                settings == null ? null : settings.getPort());
        return NetworkProxyMcpConverter.toSettings(settings);
    }

    /**
     * 保存代理设置。
     */
    @Tool(name = "saveNetworkProxy",
            description = "修改全局 HTTP 代理设置（只支持 HTTP 代理，不支持认证）。只传需要修改的字段，未传的保持当前值；"
                    + "enabled 为开关，host 只能是主机名/IP（不能带 http:// 或路径），port 范围 1~65535。"
                    + "保存后立即对所有出站请求生效。仅在用户明确要求开启/关闭代理或修改代理地址时调用，"
                    + "不确定新代理是否可用时可先调用 testNetworkProxy 测试。")
    public McpNetworkProxySettings saveNetworkProxy(
            @ToolParam(required = false, description = "是否启用全局 HTTP 代理：true 开启，false 关闭；不传保持当前值")
            Boolean enabled,
            @ToolParam(required = false, description = "代理主机：主机名、IPv4 或 IPv6（不要带协议和路径），例如 127.0.0.1；不传保持当前值")
            String host,
            @ToolParam(required = false, description = "代理端口（1~65535），例如 7890；不传保持当前值")
            Integer port) {
        if (enabled == null && host == null && port == null) {
            throw new IllegalArgumentException("没有传入任何需要修改的代理设置（enabled / host / port 至少传一个）");
        }
        NetworkProxySettings current = networkProxyService.settings();
        boolean nextEnabled = enabled != null ? enabled : current != null && current.isEnabled();
        String nextHost = host != null ? host.trim() : (current == null ? null : current.getHost());
        int nextPort = port != null ? port : (current == null ? NetworkProxySettings.DEFAULT_PORT : current.getPort());
        NetworkProxySettings settings = NetworkProxySettings.builder()
                .enabled(nextEnabled)
                .host(nextHost)
                .port(nextPort)
                .build();
        NetworkProxySettings saved = networkProxyService.save(settings);
        log.info("[Tool] saveNetworkProxy enabled={}, host={}, port={}",
                saved == null ? null : saved.isEnabled(),
                saved == null ? null : saved.getHost(),
                saved == null ? null : saved.getPort());
        return NetworkProxyMcpConverter.toSettings(saved);
    }

    /**
     * 测试代理连通性。
     */
    @Tool(name = "testNetworkProxy",
            description = "测试代理是否能连通：用指定 host 与 port 向测试地址发起一次 HTTPS 请求（超时约 8 秒），返回是否可用、耗时与说明；"
                    + "不会修改已保存的代理设置。host 与 port 都不传时测试当前已保存的代理地址。"
                    + "用户说『代理连不上』『帮我测下这个代理行不行』时调用。")
    public McpNetworkProxyTestResult testNetworkProxy(
            @ToolParam(required = false, description = "要测试的代理主机（主机名/IP）；与 port 一起传入；都省略则测试当前已保存的代理地址")
            String host,
            @ToolParam(required = false, description = "要测试的代理端口（1~65535）；与 host 一起传入；都省略则测试当前已保存的代理地址")
            Integer port) {
        NetworkProxySettings candidate;
        if (host == null && port == null) {
            candidate = null;
        } else {
            if (host == null || host.isBlank() || port == null) {
                throw new IllegalArgumentException("测试指定代理时 host 与 port 必须同时提供；要测试当前设置请两者都不传");
            }
            candidate = NetworkProxySettings.builder()
                    .enabled(true)
                    .host(host.trim())
                    .port(port)
                    .build();
        }
        NetworkProxyTestResult result = networkProxyService.test(candidate);
        log.info("[Tool] testNetworkProxy host={}, port={}, ok={}",
                candidate == null ? "current" : candidate.getHost(),
                candidate == null ? null : candidate.getPort(),
                result == null ? null : result.isOk());
        return NetworkProxyMcpConverter.toTestResult(result);
    }
}