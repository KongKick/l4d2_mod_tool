package net.kick.bis.domain.agent.service.armory.mcp.server.networkAccelerationMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 INetworkAccelerationService（Steam CDN 优选 IP 加速）包装成 AI 可调用的 @Tool 方法：
 *      查询状态、保存设置、手动触发重新测速。
 * 说明：preferredIpFor(url) 属于内部按 URL 路由查询（供图片代理/下载客户端调用），不暴露给模型。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 networkAccelerationMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.networkAccelerationMcpService.converter.NetworkAccelerationMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.networkAccelerationMcpService.valobj.McpNetworkAccelerationStatus;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationSettings;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationStatus;
import net.kick.bis.domain.network.service.INetworkAccelerationService;
import net.kick.bis.types.enums.NetworkAccelerationModeEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

/**
 * Steam CDN 优选 IP 加速类本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "网络加速", summary = "查询与切换 Steam CDN 优选 IP 加速")
@Service
@RequiredArgsConstructor
public class NetworkAccelerationMcpService {

    private final INetworkAccelerationService networkAccelerationService;

    /**
     * 查询当前网络加速状态。
     */
    @Tool(name = "getNetworkAccelerationStatus",
            description = "查询 Steam CDN 优选 IP 加速的当前状态：开关、模式（auto 自动测速 / manual 手动固定 IP）、固定 IP、"
                    + "当前实际使用的 IP 与分类、是否正在后台测速（selecting）、最近一次失败原因，以及按延迟从低到高排列的候选 IP 列表"
                    + "（最多返回前 12 个，带延迟毫秒与下载速度）。用户问『加速开了吗』『当前用的哪个 IP』『测速好了吗』时调用。")
    public McpNetworkAccelerationStatus getNetworkAccelerationStatus() {
        NetworkAccelerationStatus status = networkAccelerationService.status();
        log.info("[Tool] getNetworkAccelerationStatus enabled={}, mode={}, selecting={}",
                status == null ? null : status.isEnabled(),
                status == null || status.getMode() == null ? null : status.getMode().getValue(),
                status == null ? null : status.isSelecting());
        return NetworkAccelerationMcpConverter.toStatus(status);
    }

    /**
     * 保存网络加速设置：只修改传入的非空字段。
     */
    @Tool(name = "saveNetworkAcceleration",
            description = "修改 Steam CDN 优选 IP 加速设置，只传需要修改的字段，未传的保持当前值：enabled 开关；"
                    + "mode 只能是 auto（自动测速优选最佳 IP）或 manual（手动指定固定 IP）；fixedIp 为固定 IP（IPv4/IPv6 字面量），"
                    + "传空字符串表示清除固定 IP。注意：开启且为 auto 模式时会自动启动后台测速（selecting=true，需稍后调用 "
                    + "getNetworkAccelerationStatus 查看结果）；manual 模式且开启时必须已有或将提供 fixedIp；代理开启时优选 IP 不生效。"
                    + "仅在用户明确要求修改加速设置时调用，修改前可先 getNetworkAccelerationStatus 确认当前值。")
    public McpNetworkAccelerationStatus saveNetworkAcceleration(
            @ToolParam(required = false, description = "是否开启优选 IP 加速：true 开启，false 关闭；不传保持当前值")
            Boolean enabled,
            @ToolParam(required = false, description = "加速模式：auto（自动测速）或 manual（手动固定 IP）；不传保持当前模式")
            String mode,
            @ToolParam(required = false, description = "手动模式使用的固定 IP（IPv4/IPv6 字面量）；传空字符串表示清除；不传保持当前值")
            String fixedIp) {
        NetworkAccelerationModeEnum modeEnum = null;
        if (mode != null) {
            if (mode.isBlank()) {
                throw new IllegalArgumentException("mode 只能是 auto 或 manual");
            }
            modeEnum = NetworkAccelerationModeEnum.fromValue(mode.trim());
        }
        NetworkAccelerationStatus current = networkAccelerationService.status();
        if (enabled == null && modeEnum == null && fixedIp == null) {
            throw new IllegalArgumentException("没有传入任何需要修改的加速设置（enabled / mode / fixedIp 至少传一个）");
        }
        // 实现层每次保存都会用入参覆盖 fixedIp，因此不传时需要显式带上当前固定 IP，避免被清空
        String nextFixedIp = fixedIp != null ? fixedIp.trim() : (current == null ? null : current.getFixedIp());
        NetworkAccelerationSettings settings = NetworkAccelerationSettings.builder()
                .enabled(enabled)
                .mode(modeEnum)
                .fixedIp(nextFixedIp)
                .build();
        NetworkAccelerationStatus saved = networkAccelerationService.save(settings);
        log.info("[Tool] saveNetworkAcceleration enabled={}, mode={}, fixedIp={}",
                enabled, modeEnum == null ? null : modeEnum.getValue(), nextFixedIp);
        return NetworkAccelerationMcpConverter.toStatus(saved);
    }

    /**
     * 手动触发一次自动测速。
     */
    @Tool(name = "refreshNetworkAcceleration",
            description = "在已开启加速且处于 auto 模式时，手动触发一次后台优选 IP 测速（拉取候选 IP、测延迟、测下载速度，通常需要数秒到十几秒）。"
                    + "立即返回的状态里 selecting=true 表示正在测速，可稍后调用 getNetworkAccelerationStatus 查看结果。"
                    + "未开启加速、手动模式或代理开启时会报错。仅在用户明确要求重新测速/更换优选 IP 时调用。")
    public McpNetworkAccelerationStatus refreshNetworkAcceleration() {
        NetworkAccelerationStatus status = networkAccelerationService.refresh();
        log.info("[Tool] refreshNetworkAcceleration selecting={}", status == null ? null : status.isSelecting());
        return NetworkAccelerationMcpConverter.toStatus(status);
    }
}