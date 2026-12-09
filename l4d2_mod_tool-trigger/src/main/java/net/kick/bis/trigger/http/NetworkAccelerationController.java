package net.kick.bis.trigger.http;

/*
 * 文件职责：网络加速设置接口：读取状态、保存开关/模式/固定 IP、手动重新测速。
 * 所属层：trigger / 接口层，只做参数解析与调用领域服务，映射交给 NetworkAccelerationDtoConverter。
 * 关键依赖：domain.network 的 INetworkAccelerationService。
 * 数据流：前端设置页 → 本控制器 → 领域服务 → app_config / 后台优选任务。
 */

import net.kick.bis.api.dto.NetworkAccelerationStatusDTO;
import net.kick.bis.api.dto.SaveNetworkAccelerationRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationSettings;
import net.kick.bis.domain.network.service.INetworkAccelerationService;
import net.kick.bis.trigger.http.converter.NetworkAccelerationDtoConverter;
import net.kick.bis.types.enums.NetworkAccelerationModeEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Steam CDN 优选 IP 加速设置接口。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：无本地状态；状态与并发控制在 NetworkAccelerationService 中维护。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/network/acceleration")
public class NetworkAccelerationController {

    @Autowired
    private INetworkAccelerationService networkAccelerationService;

    @Autowired
    private NetworkAccelerationDtoConverter dtoConverter;

    /**
     * 读取当前网络加速状态与候选 IP。
     *
     * @return 开关、模式、当前 IP、候选列表与测速状态
     * 副作用：只读内存状态
     */
    @GetMapping
    public Response<NetworkAccelerationStatusDTO> get() {
        return Response.success(dtoConverter.toStatusDTO(networkAccelerationService.status()));
    }

    /**
     * 保存网络加速设置；自动模式会按需触发后台测速。
     *
     * @param requestDTO 含 enabled、mode、fixedIp
     * @return 保存后的状态；mode 非法返回 0002，手动模式缺 IP 或 IP 格式错误由全局处理器转 0002
     * 副作用：写 app_config；可能提交后台优选任务
     */
    @PostMapping
    public Response<NetworkAccelerationStatusDTO> save(
            @RequestBody SaveNetworkAccelerationRequestDTO requestDTO) {
        if (requestDTO == null) {
            return Response.error("0002", "网络加速配置不能为空");
        }
        NetworkAccelerationModeEnum mode;
        try {
            mode = NetworkAccelerationModeEnum.fromValue(requestDTO.getMode());
        } catch (IllegalArgumentException e) {
            return Response.error("0002", e.getMessage());
        }
        NetworkAccelerationSettings settings = NetworkAccelerationSettings.builder()
                .enabled(requestDTO.getEnabled())
                .mode(mode)
                .fixedIp(requestDTO.getFixedIp())
                .build();
        return Response.success(dtoConverter.toStatusDTO(networkAccelerationService.save(settings)));
    }

    /**
     * 自动模式下手动重新测速。
     *
     * @return 触发后的状态（selecting=true）；未开启或手动模式由全局处理器转 0002
     * 副作用：提交后台优选任务
     */
    @PostMapping("/refresh")
    public Response<NetworkAccelerationStatusDTO> refresh() {
        return Response.success(dtoConverter.toStatusDTO(networkAccelerationService.refresh()));
    }
}
