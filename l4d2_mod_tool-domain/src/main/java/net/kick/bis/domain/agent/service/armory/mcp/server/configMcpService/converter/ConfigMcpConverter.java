package net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：Config（领域配置）与 AI 工具 DTO（McpConfig / McpConfigUpdate）之间显式逐字段映射。
 * 注意：
 *  1. 返回值不带翻译 API Key 明文，只给 workshopTranslateCustomApiKeySet 标志。
 *  2. 更新时只拷贝调用方传入的非 null 字段：ToolConfigStore.save 也按非 null 落库，
 *     未传字段保持原值不变。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService.valobj.McpConfig;
import net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService.valobj.McpConfigUpdate;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.model.valobj.GameDirHistoryEntry;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/**
 * 配置与 AI 工具 DTO 转换器。
 */
public final class ConfigMcpConverter {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private ConfigMcpConverter() {
    }

    /**
     * Config -> McpConfig（脱敏后的配置视图）。
     *
     * @param config 领域配置
     * @return 工具返回值；config 为 null 时返回 null
     */
    public static McpConfig toMcpConfig(Config config) {
        if (config == null) {
            return null;
        }
        McpConfig result = new McpConfig();
        result.setGameDir(config.getGameDir());
        result.setAddonDir(config.getAddonDir());
        result.setGameExe(config.getGameExe());
        if (config.getGameDirHistory() != null) {
            List<String> historyPaths = config.getGameDirHistory().stream()
                    .filter(Objects::nonNull)
                    .map(GameDirHistoryEntry::getPath)
                    .filter(path -> path != null && !path.isBlank())
                    .toList();
            result.setGameDirHistory(historyPaths);
        }
        result.setRecycleRetentionDays(config.getRecycleRetentionDays());
        result.setNetworkProxyEnabled(config.getNetworkProxyEnabled());
        result.setNetworkProxyHost(config.getNetworkProxyHost());
        result.setNetworkProxyPort(config.getNetworkProxyPort());
        result.setWorkshopIpEnabled(config.getWorkshopIpEnabled());
        result.setWorkshopIpMode(config.getWorkshopIpMode());
        result.setWorkshopFixedIp(config.getWorkshopFixedIp());
        result.setWorkshopDataSource(config.getWorkshopDataSource());
        result.setWorkshopDnsMode(config.getWorkshopDnsMode());
        result.setWorkshopDnsCustomAddress(config.getWorkshopDnsCustomAddress());
        result.setWorkshopMetaEnabled(config.getWorkshopMetaEnabled());
        result.setWorkshopUpdateCheckEnabled(config.getWorkshopUpdateCheckEnabled());
        Long lastCheck = config.getWorkshopLastUpdateCheck();
        if (lastCheck != null && lastCheck > 0) {
            result.setWorkshopLastUpdateCheck(TIME_FMT.format(Instant.ofEpochMilli(lastCheck)));
        }
        result.setWorkshopTranslateEnabled(config.getWorkshopTranslateEnabled());
        result.setWorkshopTranslateProvider(config.getWorkshopTranslateProvider());
        result.setWorkshopTranslateSourceLang(config.getWorkshopTranslateSourceLang());
        result.setWorkshopTranslateTargetLang(config.getWorkshopTranslateTargetLang());
        result.setWorkshopTranslateCustomBaseUrl(config.getWorkshopTranslateCustomBaseUrl());
        result.setWorkshopTranslateCustomModelId(config.getWorkshopTranslateCustomModelId());
        String apiKey = config.getWorkshopTranslateCustomApiKey();
        result.setWorkshopTranslateCustomApiKeySet(apiKey != null && !apiKey.isBlank());
        return result;
    }

    /**
     * McpConfigUpdate -> Config（只拷贝非 null 字段，null 表示不修改）。
     *
     * @param update 工具入参
     * @return 供 IConfigStore.save 使用的局部配置；update 为 null 时返回 null
     */
    public static Config toConfig(McpConfigUpdate update) {
        if (update == null) {
            return null;
        }
        Config config = new Config();
        config.setRecycleRetentionDays(update.getRecycleRetentionDays());
        config.setNetworkProxyEnabled(update.getNetworkProxyEnabled());
        config.setNetworkProxyHost(update.getNetworkProxyHost());
        config.setNetworkProxyPort(update.getNetworkProxyPort());
        config.setWorkshopIpEnabled(update.getWorkshopIpEnabled());
        config.setWorkshopIpMode(update.getWorkshopIpMode());
        config.setWorkshopFixedIp(update.getWorkshopFixedIp());
        config.setWorkshopDataSource(update.getWorkshopDataSource());
        config.setWorkshopDnsMode(update.getWorkshopDnsMode());
        config.setWorkshopDnsCustomAddress(update.getWorkshopDnsCustomAddress());
        config.setWorkshopMetaEnabled(update.getWorkshopMetaEnabled());
        config.setWorkshopUpdateCheckEnabled(update.getWorkshopUpdateCheckEnabled());
        config.setWorkshopTranslateEnabled(update.getWorkshopTranslateEnabled());
        config.setWorkshopTranslateProvider(update.getWorkshopTranslateProvider());
        config.setWorkshopTranslateSourceLang(update.getWorkshopTranslateSourceLang());
        config.setWorkshopTranslateTargetLang(update.getWorkshopTranslateTargetLang());
        config.setWorkshopTranslateCustomBaseUrl(update.getWorkshopTranslateCustomBaseUrl());
        config.setWorkshopTranslateCustomModelId(update.getWorkshopTranslateCustomModelId());
        return config;
    }
}