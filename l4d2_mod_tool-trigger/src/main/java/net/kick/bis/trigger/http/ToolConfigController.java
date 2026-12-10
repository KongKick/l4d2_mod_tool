package net.kick.bis.trigger.http;

/*
 * 文件职责：本地工具配置接口，读取/保存 addons 目录、回收站保留天数、工坊数据源、工坊 DNS 与工坊数据。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain.cfgStore 的 IConfigStore（SQLite app_config 表）。
 * 数据流：GET 读取 app_config；POST 校验参数后按字段写入对应配置项。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.api.dto.SaveAddonDirRequestDTO;
import net.kick.bis.api.dto.SaveRecycleRetentionRequestDTO;
import net.kick.bis.api.dto.SaveWorkshopDataSourceRequestDTO;
import net.kick.bis.api.dto.SaveWorkshopDataRequestDTO;
import net.kick.bis.api.dto.SaveWorkshopDnsRequestDTO;
import net.kick.bis.api.dto.SaveWorkshopTranslateRequestDTO;
import net.kick.bis.api.dto.ToolConfigResponseDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.network.model.valobj.WorkshopDnsSettings;
import net.kick.bis.domain.workshop.service.IWorkshopUpdateService;
import net.kick.bis.trigger.http.converter.ToolConfigDtoConverter;
import net.kick.bis.types.enums.WorkshopDataSourceEnum;
import net.kick.bis.types.enums.WorkshopDnsModeEnum;
import net.kick.bis.types.enums.WorkshopTranslateLanguageEnum;
import net.kick.bis.types.enums.WorkshopTranslateProviderEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;

/**
 * 本地工具配置接口：读取与保存各配置项。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：无本地状态；并发保存由 SQLite 单连接池串行化。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/toolConfig")
public class ToolConfigController {

    @Autowired
    private IConfigStore configStore;

    @Autowired
    private ToolConfigDtoConverter dtoConverter;

    @Autowired
    private IWorkshopUpdateService workshopUpdateService;

    /**
     * 读取当前配置。
     *
     * @return 配置 DTO；不会失败
     * 副作用：只读 SQLite app_config 表
     */
    @GetMapping
    public Response<ToolConfigResponseDTO> getConfig() {
        return Response.success(dtoConverter.toResponseDTO(configStore.get()));
    }

    /**
     * 保存 addons 目录（转换为绝对路径后写入 app_config）。
     *
     * @param requestDTO 含 path，必须是已存在的目录
     * @return 成功返回 true；路径为空或目录不存在返回 0002，写库失败由全局处理器转换
     * 异常：由全局异常处理器统一转换
     * 副作用：写入或更新 app_config 表中的 addon_dir 配置项
     */
    @PostMapping("/addonDir")
    public Response<Boolean> saveAddonDir(@RequestBody SaveAddonDirRequestDTO requestDTO) {
        String path = requestDTO == null ? null : requestDTO.getPath();
        if (StringUtils.isBlank(path)) {
            return Response.error("0002", "目录路径为空");
        }
        File dir = new File(path);
        if (!dir.exists() || !dir.isDirectory()) {
            return Response.error("0002", "目录不存在：" + path);
        }
        Config config = new Config();
        config.setAddonDir(dir.getAbsolutePath());
        configStore.save(config);
        log.info("addons 目录已更新: {}", dir.getAbsolutePath());
        return Response.success(true);
    }

    /**
     * 保存回收站自动清理的保留天数。
     *
     * @param requestDTO 含 days；0 表示永不自动清理
     * @return 成功返回 true；days 为空或负数返回 0002
     * 副作用：写入或更新 app_config 表中的 recycle_retention_days 配置项
     */
    @PostMapping("/recycleRetention")
    public Response<Boolean> saveRecycleRetention(@RequestBody SaveRecycleRetentionRequestDTO requestDTO) {
        Integer days = requestDTO == null ? null : requestDTO.getDays();
        if (days == null || days < 0) {
            return Response.error("0002", "保留天数不能为负数");
        }
        Config config = new Config();
        config.setRecycleRetentionDays(days);
        configStore.save(config);
        log.info("回收站保留天数已更新: {}", days);
        return Response.success(true);
    }

    /**
     * 保存工坊数据源选择。
     *
     * @param requestDTO 含 source，必须是已注册的数据源值
     * @return 成功返回 true；值为空或未知返回 0002
     * 副作用：写入或更新 app_config 表中的 workshop_data_source 配置项
     */
    @PostMapping("/workshopDataSource")
    public Response<Boolean> saveWorkshopDataSource(@RequestBody SaveWorkshopDataSourceRequestDTO requestDTO) {
        String source = requestDTO == null ? null : requestDTO.getSource();
        if (StringUtils.isBlank(source)) {
            return Response.error("0002", "数据源不能为空");
        }
        WorkshopDataSourceEnum sourceEnum = WorkshopDataSourceEnum.fromValue(source);
        Config config = new Config();
        config.setWorkshopDataSource(sourceEnum.getValue());
        configStore.save(config);
        log.info("工坊数据源已更新: {} ({})", sourceEnum.getValue(), sourceEnum.getDesc());
        return Response.success(true);
    }

    /**
     * 保存工坊数据设置：工坊信息存储与 Mod 更新检测。
     *
     * <p>更新检测依赖 `.meta` 中的工坊 ID 与下载时间，因此信息存储关闭时不能单独开启。
     * 只影响后续下载的工坊文件与扫描结果，不会删除已有的 `.meta`。
     *
     * @param requestDTO 含 metaEnabled 与 updateCheckEnabled
     * @return 成功返回 true；参数缺失或依赖冲突返回 0002
     * 副作用：写入或更新 app_config 表中的 workshop_meta_enabled / workshop_update_check_enabled
     */
    @PostMapping("/workshopData")
    public Response<Boolean> saveWorkshopData(@RequestBody SaveWorkshopDataRequestDTO requestDTO) {
        if (requestDTO == null || requestDTO.getMetaEnabled() == null) {
            return Response.error("0002", "请指定工坊信息存储开关");
        }
        boolean metaEnabled = requestDTO.getMetaEnabled();
        boolean updateCheckEnabled = Boolean.TRUE.equals(requestDTO.getUpdateCheckEnabled());
        if (updateCheckEnabled && !metaEnabled) {
            return Response.error("0002", "开启 Mod 更新检测前，请先开启工坊信息存储");
        }
        Config config = new Config();
        config.setWorkshopMetaEnabled(metaEnabled);
        config.setWorkshopUpdateCheckEnabled(updateCheckEnabled);
        configStore.save(config);
        log.info("工坊数据设置已更新: meta={}, updateCheck={}", metaEnabled, updateCheckEnabled);
        if (updateCheckEnabled) {
            // 开启后立即在后台跑一次，用户无需等到下一个小时调度
            workshopUpdateService.checkAsync();
        }
        return Response.success(true);
    }

    /**
     * 保存工坊翻译设置：开关、服务商、源/目标语言与自定义 AI 参数。
     *
     * <p>自定义 AI 的 API Key 为空表示保留已保存的值；接口只回传“是否已设置”，不回传明文。
     *
     * @param requestDTO 含 enabled、provider、sourceLang、targetLang 与自定义 AI 字段
     * @return 成功返回 true；目标语言为自动检测、语言非法或 Base URL 格式错误返回 0002
     * 副作用：写入或更新 app_config 表中的 workshop_translate_* 配置项
     */
    @PostMapping("/workshopTranslate")
    public Response<Boolean> saveWorkshopTranslate(@RequestBody SaveWorkshopTranslateRequestDTO requestDTO) {
        if (requestDTO == null || requestDTO.getEnabled() == null) {
            return Response.error("0002", "请指定工坊翻译开关");
        }
        boolean enabled = requestDTO.getEnabled();
        WorkshopTranslateProviderEnum provider =
                WorkshopTranslateProviderEnum.fromValue(requestDTO.getProvider());
        WorkshopTranslateLanguageEnum sourceLang =
                WorkshopTranslateLanguageEnum.fromValue(requestDTO.getSourceLang());
        WorkshopTranslateLanguageEnum targetLang =
                WorkshopTranslateLanguageEnum.fromValue(requestDTO.getTargetLang());
        if (targetLang.isAuto()) {
            return Response.error("0002", "翻译目标语言不能为自动检测");
        }

        String baseUrl = StringUtils.trimToEmpty(requestDTO.getCustomBaseUrl());
        String modelId = StringUtils.trimToEmpty(requestDTO.getCustomModelId());
        String apiKey = StringUtils.trimToEmpty(requestDTO.getCustomApiKey());
        // 只校验已填写的 URL 格式；允许先保存不完整的自定义配置，翻译时失败会回退原文
        if (!baseUrl.isBlank()
                && !baseUrl.startsWith("http://")
                && !baseUrl.startsWith("https://")) {
            return Response.error("0002", "自定义 AI 的 Base URL 必须以 http:// 或 https:// 开头");
        }

        Config config = new Config();
        config.setWorkshopTranslateEnabled(enabled);
        config.setWorkshopTranslateProvider(provider.getValue());
        config.setWorkshopTranslateSourceLang(sourceLang.getValue());
        config.setWorkshopTranslateTargetLang(targetLang.getValue());
        config.setWorkshopTranslateCustomBaseUrl(baseUrl);
        config.setWorkshopTranslateCustomModelId(modelId);
        // 空白表示不覆盖已保存的 Key，避免用户在设置页只改语言时把 Key 清掉
        config.setWorkshopTranslateCustomApiKey(apiKey.isBlank() ? null : apiKey);
        configStore.save(config);
        log.info("工坊翻译设置已更新: enabled={}, provider={}, source={}, target={}",
                enabled, provider.getValue(), sourceLang.getValue(), targetLang.getValue());
        return Response.success(true);
    }

    /**
     * 保存工坊 DNS 设置。
     *
     * <p>只影响本工具后续的工坊列表、详情与链接解析请求，不修改 Windows 系统 DNS；
     * 图片和 Mod 文件下载继续走网络加速模块。
     *
     * @param requestDTO 含 mode，custom 模式还需要 customAddress
     * @return 成功返回 true；模式未知或自定义地址非法返回 0002
     * 副作用：写入或更新 app_config 表中的 workshop_dns_mode / workshop_dns_custom_address
     */
    @PostMapping("/workshopDns")
    public Response<Boolean> saveWorkshopDns(@RequestBody SaveWorkshopDnsRequestDTO requestDTO) {
        String modeValue = requestDTO == null ? null : requestDTO.getMode();
        if (StringUtils.isBlank(modeValue)) {
            return Response.error("0002", "工坊 DNS 模式不能为空");
        }
        WorkshopDnsModeEnum mode;
        try {
            mode = WorkshopDnsModeEnum.fromValue(modeValue);
        } catch (IllegalArgumentException e) {
            return Response.error("0002", e.getMessage());
        }

        String customAddress = requestDTO.getCustomAddress() == null
                ? ""
                : requestDTO.getCustomAddress().trim();
        if (mode == WorkshopDnsModeEnum.CUSTOM) {
            if (StringUtils.isBlank(customAddress)) {
                return Response.error("0002", "请输入自定义 DNS 地址");
            }
            if (!WorkshopDnsSettings.isValidAddress(customAddress)) {
                return Response.error("0002", "自定义 DNS 必须是单个有效的 IPv4 或 IPv6 地址");
            }
        }

        Config config = new Config();
        config.setWorkshopDnsMode(mode.getValue());
        config.setWorkshopDnsCustomAddress(customAddress);
        configStore.save(config);
        log.info("工坊 DNS 已更新: {} ({}){}", mode.getValue(), mode.getDesc(),
                mode == WorkshopDnsModeEnum.CUSTOM ? " / " + customAddress : "");
        return Response.success(true);
    }
}
