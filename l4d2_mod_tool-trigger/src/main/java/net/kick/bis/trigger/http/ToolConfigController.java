package net.kick.bis.trigger.http;

/*
 * 文件职责：本地工具配置接口，读取/保存 addons 目录、回收站保留天数、工坊数据源与工坊 DNS。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain.cfgStore 的 IConfigStore（SQLite app_config 表）。
 * 数据流：GET 读取 app_config；POST 校验参数后按字段写入对应配置项。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.api.dto.SaveAddonDirRequestDTO;
import net.kick.bis.api.dto.SaveRecycleRetentionRequestDTO;
import net.kick.bis.api.dto.SaveWorkshopDataSourceRequestDTO;
import net.kick.bis.api.dto.SaveWorkshopDnsRequestDTO;
import net.kick.bis.api.dto.ToolConfigResponseDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.network.model.valobj.WorkshopDnsSettings;
import net.kick.bis.trigger.http.converter.ToolConfigDtoConverter;
import net.kick.bis.types.enums.WorkshopDataSourceEnum;
import net.kick.bis.types.enums.WorkshopDnsModeEnum;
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
