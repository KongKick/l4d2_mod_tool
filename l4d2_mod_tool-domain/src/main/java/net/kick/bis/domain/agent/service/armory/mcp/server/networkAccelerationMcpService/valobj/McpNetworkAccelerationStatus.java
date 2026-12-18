package net.kick.bis.domain.agent.service.armory.mcp.server.networkAccelerationMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：Steam CDN 优选 IP 加速状态的 MCP 精简视图，候选列表最多返回前 12 个。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 网络加速状态快照。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpNetworkAccelerationStatus {

    /** 总开关是否开启 */
    private boolean enabled;

    /** 当前加速模式：auto / manual */
    private String mode;

    /** 手动模式的固定 IP；可能为空 */
    private String fixedIp;

    /** 当前实际使用的 IP；未开启、尚未优选或手动模式未配置时为空 */
    private String currentIp;

    /** 当前 IP 的分类，例如「steam官方-新加坡」或「手动指定」 */
    private String currentCategory;

    /** 是否正在后台测速优选 */
    private boolean selecting;

    /** 最近一次优选失败的原因；成功时为空 */
    private String lastError;

    /** 候选 IP 总数 */
    private int candidateCount;

    /** 候选列表是否被截断（仅返回前 12 个） */
    private boolean candidatesTruncated;

    /** 候选 IP 列表（按延迟从低到高，最多 12 个） */
    @Builder.Default
    private List<McpNetworkIpOption> candidates = new ArrayList<>();
}