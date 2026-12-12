package net.kick.bis.domain.cfgStore.service;

/*
 * 文件职责：本地工具配置的领域服务，读写 SQLite 的 app_config 表（通过 IAppConfigRepository）。
 * 所属层：领域服务层（domain.cfgStore）。
 * 关键依赖：IAppConfigRepository（infrastructure 实现，SQLite + MyBatis-Plus）。
 * 数据流：Controller -> get/save -> Repository -> app_config 表；配置以键值对存储，
 *         包含游戏根目录、自定义启动程序、addons 目录、游戏目录历史、回收站保留天数、网络加速、工坊数据源、工坊 DNS、工坊数据与工坊翻译。
 */

import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.model.valobj.GameDirHistoryEntry;
import net.kick.bis.domain.cfgStore.adapter.repository.IAppConfigRepository;
import net.kick.bis.types.common.GamePathSupport;
import net.kick.bis.types.enums.WorkshopDataSourceEnum;
import net.kick.bis.types.enums.WorkshopDnsModeEnum;
import net.kick.bis.types.enums.WorkshopTranslateLanguageEnum;
import net.kick.bis.types.enums.WorkshopTranslateProviderEnum;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地工具配置：读取与按字段增量保存 app_config 中的配置项。
 *
 * <p>生命周期：Spring 单例（@Service），不缓存配置，每次读写直接访问 SQLite。
 * 线程安全：单次读写由 SQLite 连接（单连接池）串行化；get 每次返回新建的 Config，调用方修改不会影响库。
 * 游戏目录历史采用“读取当前列表 → 更新 → 整段写回”的方式，桌面端设置页只有一个写入入口。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class ToolConfigStore implements IConfigStore {

    /** 历史记录只保留最近 20 次，避免配置值无限增长 */
    private static final int GAME_DIR_HISTORY_LIMIT = 20;

    private static final TypeReference<List<GameDirHistoryEntry>> GAME_DIR_HISTORY_TYPE =
            new TypeReference<>() {
            };

    @Autowired
    private IAppConfigRepository appConfigRepository;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 读取当前配置。
     *
     * @return 新建的 Config 对象，永不为 null；未配置的字段为 null
     * 副作用：只读 app_config 表
     */
    @Override
    public Config get() {
        Config config = new Config();
        String addonDir = appConfigRepository.find(KEY_ADDON_DIR);
        String gameDir = appConfigRepository.find(KEY_GAME_DIR);
        if (StringUtils.isBlank(gameDir)) {
            // 兼容旧配置：旧版只保存 addons 目录，标准结构下反推游戏根目录供设置页展示
            gameDir = GamePathSupport.deriveGameRoot(addonDir);
        } else {
            // 游戏根目录是唯一入口；addons 始终按 <游戏根目录>/left4dead2/addons 派生
            String derivedAddons = GamePathSupport.resolveAddons(gameDir);
            if (StringUtils.isNotBlank(derivedAddons)) {
                addonDir = derivedAddons;
            }
        }
        config.setGameDir(gameDir);
        config.setGameExe(appConfigRepository.find(KEY_GAME_EXE));
        config.setAddonDir(addonDir);
        config.setGameDirHistory(readGameDirHistory());
        config.setRecycleRetentionDays(parseDays(appConfigRepository.find(KEY_RECYCLE_RETENTION_DAYS)));
        config.setNetworkProxyEnabled(parseBoolean(appConfigRepository.find(KEY_NETWORK_PROXY_ENABLED)));
        config.setNetworkProxyHost(defaultIfBlank(appConfigRepository.find(KEY_NETWORK_PROXY_HOST), "127.0.0.1"));
        config.setNetworkProxyPort(parsePort(appConfigRepository.find(KEY_NETWORK_PROXY_PORT)));
        config.setWorkshopIpEnabled(parseBoolean(appConfigRepository.find(KEY_WORKSHOP_IP_ENABLED)));
        config.setWorkshopIpMode(defaultIfBlank(appConfigRepository.find(KEY_WORKSHOP_IP_MODE), "auto"));
        config.setWorkshopFixedIp(appConfigRepository.find(KEY_WORKSHOP_FIXED_IP));
        config.setWorkshopDataSource(parseWorkshopDataSource(appConfigRepository.find(KEY_WORKSHOP_DATA_SOURCE)));
        config.setWorkshopDnsMode(parseWorkshopDnsMode(appConfigRepository.find(KEY_WORKSHOP_DNS_MODE)));
        config.setWorkshopDnsCustomAddress(appConfigRepository.find(KEY_WORKSHOP_DNS_CUSTOM_ADDRESS));
        config.setWorkshopMetaEnabled(parseBoolean(appConfigRepository.find(KEY_WORKSHOP_META_ENABLED), true));
        config.setWorkshopUpdateCheckEnabled(parseBoolean(
                appConfigRepository.find(KEY_WORKSHOP_UPDATE_CHECK_ENABLED), false));
        config.setWorkshopLastUpdateCheck(parseLong(appConfigRepository.find(KEY_WORKSHOP_LAST_UPDATE_CHECK)));
        config.setWorkshopTranslateEnabled(parseBoolean(
                appConfigRepository.find(KEY_WORKSHOP_TRANSLATE_ENABLED), true));
        config.setWorkshopTranslateProvider(
                parseWorkshopTranslateProvider(appConfigRepository.find(KEY_WORKSHOP_TRANSLATE_PROVIDER)));
        config.setWorkshopTranslateSourceLang(
                parseWorkshopTranslateLanguage(appConfigRepository.find(KEY_WORKSHOP_TRANSLATE_SOURCE_LANG),
                        WorkshopTranslateLanguageEnum.AUTO));
        // 目标语言不能是自动检测；旧版本或手工写坏的配置统一回退简体中文
        WorkshopTranslateLanguageEnum targetLang =
                WorkshopTranslateLanguageEnum.fromConfig(
                        appConfigRepository.find(KEY_WORKSHOP_TRANSLATE_TARGET_LANG),
                        WorkshopTranslateLanguageEnum.ZH_HANS);
        config.setWorkshopTranslateTargetLang(
                (targetLang.isAuto() ? WorkshopTranslateLanguageEnum.ZH_HANS : targetLang).getValue());
        config.setWorkshopTranslateCustomBaseUrl(
                appConfigRepository.find(KEY_WORKSHOP_TRANSLATE_CUSTOM_BASE_URL));
        config.setWorkshopTranslateCustomApiKey(
                appConfigRepository.find(KEY_WORKSHOP_TRANSLATE_CUSTOM_API_KEY));
        config.setWorkshopTranslateCustomModelId(
                appConfigRepository.find(KEY_WORKSHOP_TRANSLATE_CUSTOM_MODEL_ID));
        return config;
    }

    /**
     * 保存游戏根目录，并把本次选择写入最近历史。
     *
     * <p>同一路径再次选择时更新时间并置顶，不产生重复项；路径比较忽略大小写，
     * 以适配 Windows 文件系统。
     *
     * @param gameDir  游戏根目录绝对路径
     * @param addonDir 由游戏根目录派生的 addons 目录
     * @throws IllegalArgumentException 参数为空
     * 副作用：写入或更新 app_config 表中的 game_dir、addon_dir、game_dir_history
     */
    @Override
    public void saveGameDirSelection(String gameDir, String addonDir) {
        if (StringUtils.isBlank(gameDir) || StringUtils.isBlank(addonDir)) {
            throw new IllegalArgumentException("游戏目录与 addons 目录不能为空");
        }
        String normalizedGameDir = trimTrailingSeparator(gameDir.trim());
        List<GameDirHistoryEntry> history = new ArrayList<>(readGameDirHistory());
        history.removeIf(entry -> entry == null
                || StringUtils.isBlank(entry.getPath())
                || trimTrailingSeparator(entry.getPath().trim()).equalsIgnoreCase(normalizedGameDir));
        history.add(0, new GameDirHistoryEntry(normalizedGameDir, System.currentTimeMillis()));
        if (history.size() > GAME_DIR_HISTORY_LIMIT) {
            history = new ArrayList<>(history.subList(0, GAME_DIR_HISTORY_LIMIT));
        }

        Config config = new Config();
        config.setGameDir(normalizedGameDir);
        config.setAddonDir(addonDir);
        config.setGameDirHistory(history);
        save(config);
    }

    /**
     * 保存用户自定义启动程序；空白值表示恢复自动识别 left4dead2.exe。
     *
     * @param path 启动程序绝对路径，或空字符串
     * 副作用：写入或更新 app_config 表中的 game_exe
     */
    @Override
    public void saveGameExeSelection(String path) {
        Config config = new Config();
        config.setGameExe(path == null ? "" : path.trim());
        save(config);
    }

    /**
     * 删除一条游戏根目录历史记录。
     *
     * <p>当前正在使用的目录不能被删除；删除不存在的记录时返回非法参数，
     * 让设置页可以提示记录已失效，而不是静默成功。
     *
     * @param path 要删除的历史路径
     * @throws IllegalArgumentException 参数为空、当前目录或历史中不存在
     * 副作用：写入或更新 app_config 表中的 game_dir_history
     */
    @Override
    public void removeGameDirHistoryEntry(String path) {
        if (StringUtils.isBlank(path)) {
            throw new IllegalArgumentException("历史记录路径为空");
        }
        String targetPath = trimTrailingSeparator(path.trim());
        String currentGameDir = appConfigRepository.find(KEY_GAME_DIR);
        if (StringUtils.isBlank(currentGameDir)) {
            currentGameDir = GamePathSupport.deriveGameRoot(appConfigRepository.find(KEY_ADDON_DIR));
        }
        if (StringUtils.isNotBlank(currentGameDir)
                && trimTrailingSeparator(currentGameDir.trim()).equalsIgnoreCase(targetPath)) {
            throw new IllegalArgumentException("当前游戏目录不能删除");
        }

        List<GameDirHistoryEntry> history = new ArrayList<>(readGameDirHistory());
        boolean removed = history.removeIf(entry -> entry != null
                && StringUtils.isNotBlank(entry.getPath())
                && trimTrailingSeparator(entry.getPath().trim()).equalsIgnoreCase(targetPath));
        if (!removed) {
            throw new IllegalArgumentException("历史记录不存在：" + path);
        }
        Config config = new Config();
        config.setGameDirHistory(history);
        save(config);
    }

    /**
     * 保存配置（只覆盖本类已知的配置项，未涉及的键保持不变）。
     *
     * @param config 新配置，null 抛 IllegalArgumentException
     * @throws IllegalStateException 数据库写入失败
     * 副作用：写入或更新 app_config 表中的配置行
     */
    @Override
    public void save(Config config) {
        if (config == null) {
            throw new IllegalArgumentException("配置不能为空");
        }
        // 只写入显式提供的字段：保存保留天数时不能把 addons 目录清空
        if (config.getGameDir() != null) {
            appConfigRepository.upsert(KEY_GAME_DIR, config.getGameDir());
        }
        if (config.getGameExe() != null) {
            appConfigRepository.upsert(KEY_GAME_EXE, config.getGameExe().trim());
        }
        if (config.getAddonDir() != null) {
            appConfigRepository.upsert(KEY_ADDON_DIR, config.getAddonDir());
        }
        if (config.getGameDirHistory() != null) {
            appConfigRepository.upsert(KEY_GAME_DIR_HISTORY, writeGameDirHistory(config.getGameDirHistory()));
        }
        if (config.getRecycleRetentionDays() != null) {
            appConfigRepository.upsert(KEY_RECYCLE_RETENTION_DAYS,
                    String.valueOf(Math.max(0, config.getRecycleRetentionDays())));
        }
        if (config.getNetworkProxyEnabled() != null) {
            appConfigRepository.upsert(KEY_NETWORK_PROXY_ENABLED,
                    String.valueOf(config.getNetworkProxyEnabled()));
        }
        if (config.getNetworkProxyHost() != null) {
            appConfigRepository.upsert(KEY_NETWORK_PROXY_HOST, config.getNetworkProxyHost().trim());
        }
        if (config.getNetworkProxyPort() != null) {
            appConfigRepository.upsert(KEY_NETWORK_PROXY_PORT,
                    String.valueOf(config.getNetworkProxyPort()));
        }
        if (config.getWorkshopIpEnabled() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_IP_ENABLED,
                    String.valueOf(config.getWorkshopIpEnabled()));
        }
        if (config.getWorkshopIpMode() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_IP_MODE, config.getWorkshopIpMode());
        }
        if (config.getWorkshopFixedIp() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_FIXED_IP, config.getWorkshopFixedIp());
        }
        if (config.getWorkshopDataSource() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_DATA_SOURCE,
                    WorkshopDataSourceEnum.fromValue(config.getWorkshopDataSource()).getValue());
        }
        if (config.getWorkshopDnsMode() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_DNS_MODE,
                    WorkshopDnsModeEnum.fromValue(config.getWorkshopDnsMode()).getValue());
        }
        if (config.getWorkshopDnsCustomAddress() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_DNS_CUSTOM_ADDRESS,
                    config.getWorkshopDnsCustomAddress().trim());
        }
        if (config.getWorkshopMetaEnabled() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_META_ENABLED,
                    String.valueOf(config.getWorkshopMetaEnabled()));
        }
        if (config.getWorkshopUpdateCheckEnabled() != null) {
            // 更新检测依赖 .meta 中的下载时间与工坊 ID，信息存储关闭时不能单独开启
            boolean updateEnabled = config.getWorkshopUpdateCheckEnabled()
                    && !Boolean.FALSE.equals(config.getWorkshopMetaEnabled());
            appConfigRepository.upsert(KEY_WORKSHOP_UPDATE_CHECK_ENABLED,
                    String.valueOf(updateEnabled));
        }
        if (config.getWorkshopLastUpdateCheck() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_LAST_UPDATE_CHECK,
                    String.valueOf(Math.max(0, config.getWorkshopLastUpdateCheck())));
        }
        if (config.getWorkshopTranslateEnabled() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_TRANSLATE_ENABLED,
                    String.valueOf(config.getWorkshopTranslateEnabled()));
        }
        if (config.getWorkshopTranslateProvider() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_TRANSLATE_PROVIDER,
                    WorkshopTranslateProviderEnum.fromValue(config.getWorkshopTranslateProvider()).getValue());
        }
        if (config.getWorkshopTranslateSourceLang() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_TRANSLATE_SOURCE_LANG,
                    WorkshopTranslateLanguageEnum.fromValue(config.getWorkshopTranslateSourceLang()).getValue());
        }
        if (config.getWorkshopTranslateTargetLang() != null) {
            WorkshopTranslateLanguageEnum target =
                    WorkshopTranslateLanguageEnum.fromValue(config.getWorkshopTranslateTargetLang());
            if (target.isAuto()) {
                throw new IllegalArgumentException("翻译目标语言不能为自动检测");
            }
            appConfigRepository.upsert(KEY_WORKSHOP_TRANSLATE_TARGET_LANG, target.getValue());
        }
        if (config.getWorkshopTranslateCustomBaseUrl() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_TRANSLATE_CUSTOM_BASE_URL,
                    config.getWorkshopTranslateCustomBaseUrl().trim());
        }
        if (config.getWorkshopTranslateCustomApiKey() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_TRANSLATE_CUSTOM_API_KEY,
                    config.getWorkshopTranslateCustomApiKey().trim());
        }
        if (config.getWorkshopTranslateCustomModelId() != null) {
            appConfigRepository.upsert(KEY_WORKSHOP_TRANSLATE_CUSTOM_MODEL_ID,
                    config.getWorkshopTranslateCustomModelId().trim());
        }
    }

    /** 读取游戏目录历史；配置缺失或 JSON 损坏时按空历史处理，不阻塞设置页 */
    private List<GameDirHistoryEntry> readGameDirHistory() {
        String raw = appConfigRepository.find(KEY_GAME_DIR_HISTORY);
        if (StringUtils.isBlank(raw)) {
            return List.of();
        }
        try {
            List<GameDirHistoryEntry> history = objectMapper.readValue(raw, GAME_DIR_HISTORY_TYPE);
            if (history == null) {
                return List.of();
            }
            return history.stream()
                    .filter(entry -> entry != null && StringUtils.isNotBlank(entry.getPath()))
                    .limit(GAME_DIR_HISTORY_LIMIT)
                    .toList();
        } catch (Exception e) {
            log.warn("解析游戏目录历史失败，按空历史处理: {}", e.getMessage());
            return List.of();
        }
    }

    /** 将历史记录序列化为 JSON；序列化失败只记日志，不影响游戏目录本身保存 */
    private String writeGameDirHistory(List<GameDirHistoryEntry> history) {
        try {
            return objectMapper.writeValueAsString(history);
        } catch (Exception e) {
            log.warn("序列化游戏目录历史失败: {}", e.getMessage());
            return "[]";
        }
    }

    /** 去掉路径末尾多余的分隔符，用于历史去重与展示；保留盘符根路径 */
    private String trimTrailingSeparator(String path) {
        String result = path;
        while (result.length() > 3 && (result.endsWith("\\") || result.endsWith("/"))) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /** 工坊数据源缺失或非法时回退老唐镜像，避免一条脏配置让整个工坊不可用 */
    private String parseWorkshopDataSource(String value) {
        try {
            return WorkshopDataSourceEnum.fromValue(value).getValue();
        } catch (IllegalArgumentException e) {
            return WorkshopDataSourceEnum.LAOYUTANG.getValue();
        }
    }

    /** 工坊 DNS 模式缺失或非法时回退系统 DNS，保持加入该功能前的解析行为 */
    private String parseWorkshopDnsMode(String value) {
        try {
            return WorkshopDnsModeEnum.fromValue(value).getValue();
        } catch (IllegalArgumentException e) {
            return WorkshopDnsModeEnum.SYSTEM.getValue();
        }
    }

    /** 翻译服务商缺失或非法时回退微软翻译，与原项目默认值一致 */
    private String parseWorkshopTranslateProvider(String value) {
        return WorkshopTranslateProviderEnum.fromConfig(
                value, WorkshopTranslateProviderEnum.MICROSOFT).getValue();
    }

    /** 翻译语言缺失或非法时回退指定默认值 */
    private String parseWorkshopTranslateLanguage(String value, WorkshopTranslateLanguageEnum fallback) {
        return WorkshopTranslateLanguageEnum.fromConfig(value, fallback).getValue();
    }

    /** 解析布尔配置；缺失或非法按 false 处理 */
    private Boolean parseBoolean(String value) {
        return parseBoolean(value, false);
    }

    /** 解析布尔配置；缺失或非法按默认值处理 */
    private Boolean parseBoolean(String value, boolean defaultValue) {
        return value == null || value.isBlank() ? defaultValue : Boolean.parseBoolean(value.trim());
    }

    /** 解析 epoch 毫秒时间；缺失或非法返回 null */
    private Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 空值回退默认值 */
    private String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    /** 解析代理端口；缺失或非法回退 Clash 默认 HTTP 端口 7890 */
    private Integer parsePort(String value) {
        if (value == null || value.isBlank()) {
            return 7890;
        }
        try {
            int port = Integer.parseInt(value.trim());
            return port >= 1 && port <= 65535 ? port : 7890;
        } catch (NumberFormatException e) {
            return 7890;
        }
    }

    /** 解析保留天数；缺失或非法按 0（永不清理）处理 */
    private Integer parseDays(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(value.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
