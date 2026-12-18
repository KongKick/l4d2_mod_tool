package net.kick.bis.domain.agent.service.armory.mcp.server.networkAccelerationMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：NetworkAccelerationStatus 转为 MCP 精简视图，候选列表截断到前 12 个。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.networkAccelerationMcpService.valobj.McpNetworkAccelerationStatus;
import net.kick.bis.domain.agent.service.armory.mcp.server.networkAccelerationMcpService.valobj.McpNetworkIpOption;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationStatus;
import net.kick.bis.domain.network.model.valobj.NetworkIpOption;

import java.util.ArrayList;
import java.util.List;

/**
 * 网络加速状态 → MCP 返回对象。
 */
public final class NetworkAccelerationMcpConverter {

    /** 返回的候选 IP 数量上限 */
    private static final int MAX_CANDIDATES = 12;

    private NetworkAccelerationMcpConverter() {
    }

    public static McpNetworkAccelerationStatus toStatus(NetworkAccelerationStatus source) {
        if (source == null) {
            return McpNetworkAccelerationStatus.builder().build();
        }
        List<NetworkIpOption> all = source.getCandidates() == null ? List.of() : source.getCandidates();
        List<McpNetworkIpOption> candidates = new ArrayList<>();
        for (NetworkIpOption option : all) {
            if (option == null) {
                continue;
            }
            if (candidates.size() >= MAX_CANDIDATES) {
                break;
            }
            candidates.add(McpNetworkIpOption.builder()
                    .ip(option.getIp())
                    .category(option.getCategory())
                    .latencyMs(option.getLatencyMs())
                    .speedBytesPerSec(option.getSpeedBytesPerSec())
                    .build());
        }
        return McpNetworkAccelerationStatus.builder()
                .enabled(source.isEnabled())
                .mode(source.getMode() == null ? null : source.getMode().getValue())
                .fixedIp(source.getFixedIp())
                .currentIp(source.getCurrentIp())
                .currentCategory(source.getCurrentCategory())
                .selecting(source.isSelecting())
                .lastError(source.getLastError())
                .candidateCount(all.size())
                .candidatesTruncated(all.size() > candidates.size())
                .candidates(candidates)
                .build();
    }
}