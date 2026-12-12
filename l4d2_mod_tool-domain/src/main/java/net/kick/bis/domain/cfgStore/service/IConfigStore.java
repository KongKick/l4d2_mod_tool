package net.kick.bis.domain.cfgStore.service;

import net.kick.bis.domain.cfgStore.model.valobj.Config;

public interface IConfigStore {

    /** app_config 表中 L4D2 游戏根目录配置项的键名 */
    String KEY_GAME_DIR = "game_dir";

    /** app_config 表中 addons 目录配置项的键名 */
    String KEY_ADDON_DIR = "addon_dir";

    /** app_config 表中用户自定义启动程序的键名；空值表示自动识别 left4dead2.exe */
    String KEY_GAME_EXE = "game_exe";

    /** app_config 表中游戏根目录历史记录的键名（JSON 数组，最新在前） */
    String KEY_GAME_DIR_HISTORY = "game_dir_history";

    /** app_config 表中回收站自动清理保留天数的键名（0 表示永不清理） */
    String KEY_RECYCLE_RETENTION_DAYS = "recycle_retention_days";

    /** app_config 表中全局 HTTP 代理总开关的键名（true / false） */
    String KEY_NETWORK_PROXY_ENABLED = "network_proxy_enabled";

    /** app_config 表中 HTTP 代理主机的键名 */
    String KEY_NETWORK_PROXY_HOST = "network_proxy_host";

    /** app_config 表中 HTTP 代理端口的键名 */
    String KEY_NETWORK_PROXY_PORT = "network_proxy_port";

    /** app_config 表中 Steam CDN 优选 IP 总开关的键名（true / false） */
    String KEY_WORKSHOP_IP_ENABLED = "workshop_ip_enabled";

    /** app_config 表中优选 IP 加速模式的键名（auto / manual） */
    String KEY_WORKSHOP_IP_MODE = "workshop_ip_mode";

    /** app_config 表中手动模式固定 IP 的键名 */
    String KEY_WORKSHOP_FIXED_IP = "workshop_fixed_ip";

    /** app_config 表中工坊数据源的键名（laoyutang / zhrradiant） */
    String KEY_WORKSHOP_DATA_SOURCE = "workshop_data_source";

    /** app_config 表中工坊 DNS 模式的键名（system / dnspod / alidns / custom） */
    String KEY_WORKSHOP_DNS_MODE = "workshop_dns_mode";

    /** app_config 表中自定义工坊 DNS 地址的键名 */
    String KEY_WORKSHOP_DNS_CUSTOM_ADDRESS = "workshop_dns_custom_address";

    /** app_config 表中工坊信息存储总开关的键名（true / false） */
    String KEY_WORKSHOP_META_ENABLED = "workshop_meta_enabled";

    /** app_config 表中 Mod 更新检测总开关的键名（true / false） */
    String KEY_WORKSHOP_UPDATE_CHECK_ENABLED = "workshop_update_check_enabled";

    /** app_config 表中上次成功更新检测时间的键名（epoch 毫秒） */
    String KEY_WORKSHOP_LAST_UPDATE_CHECK = "workshop_last_update_check";

    /** app_config 表中工坊翻译总开关的键名（true / false） */
    String KEY_WORKSHOP_TRANSLATE_ENABLED = "workshop_translate_enabled";

    /** app_config 表中工坊翻译服务商的键名（microsoft / yandex / custom） */
    String KEY_WORKSHOP_TRANSLATE_PROVIDER = "workshop_translate_provider";

    /** app_config 表中工坊翻译源语言的键名（auto 或语言值） */
    String KEY_WORKSHOP_TRANSLATE_SOURCE_LANG = "workshop_translate_source_lang";

    /** app_config 表中工坊翻译目标语言的键名（语言值，不能为 auto） */
    String KEY_WORKSHOP_TRANSLATE_TARGET_LANG = "workshop_translate_target_lang";

    /** app_config 表中自定义 AI 翻译 Base URL 的键名 */
    String KEY_WORKSHOP_TRANSLATE_CUSTOM_BASE_URL = "workshop_translate_custom_base_url";

    /** app_config 表中自定义 AI 翻译 API Key 的键名 */
    String KEY_WORKSHOP_TRANSLATE_CUSTOM_API_KEY = "workshop_translate_custom_api_key";

    /** app_config 表中自定义 AI 翻译模型 ID 的键名 */
    String KEY_WORKSHOP_TRANSLATE_CUSTOM_MODEL_ID = "workshop_translate_custom_model_id";

    /**
     * 读取当前配置。
     *
     * @return 新建的 Config 对象，永不为 null；未配置的字段为 null
     * 副作用：只读 app_config 表
     */
    Config get();

    /**
     * 保存游戏根目录，并把本次选择写入最近历史。
     *
     * <p>同一路径再次选择时不新增重复项，而是更新时间并置顶；历史最多保留 20 条。
     *
     * @param gameDir  游戏根目录绝对路径
     * @param addonDir 由游戏根目录派生的 addons 目录
     * @throws IllegalArgumentException 参数为空
     * @throws IllegalStateException    数据库写入失败
     * 副作用：写入 game_dir、addon_dir、game_dir_history 三个配置项
     */
    void saveGameDirSelection(String gameDir, String addonDir);

    /**
     * 保存用户自定义启动程序；空字符串表示恢复自动识别 left4dead2.exe。
     *
     * @param path 启动程序绝对路径，或空字符串
     * 副作用：写入或更新 game_exe 配置项
     */
    void saveGameExeSelection(String path);

    /**
     * 删除一条游戏根目录历史记录。
     *
     * <p>当前正在使用的游戏目录不允许删除；路径不存在时视为非法请求。
     *
     * @param path 要删除的历史路径
     * @throws IllegalArgumentException 参数为空、当前目录或历史中不存在
     * @throws IllegalStateException    数据库写入失败
     * 副作用：写入 game_dir_history 配置项
     */
    void removeGameDirHistoryEntry(String path);

    /**
     * 保存配置（只覆盖显式提供的字段，未涉及的键保持不变）。
     *
     * @param config 新配置，null 抛 IllegalArgumentException；字段为 null 表示不修改该项
     * @throws IllegalStateException 数据库写入失败
     * 副作用：写入或更新 app_config 表中的配置行
     */
    void save(Config config);
}
