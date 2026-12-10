package net.kick.bis.trigger.http;

/*
 * 文件职责：网络代理设置接口：读取、保存与连通性测试。
 * 所属层：trigger / 接口层，只做参数校验与调用领域服务，映射交给 NetworkProxyDtoConverter。
 * 关键依赖：domain.network 的 INetworkProxyService。
 * 数据流：设置页 → 本控制器 → 领域服务 → app_config / 测试 HTTP 请求。
 */

import net.kick.bis.api.dto.NetworkProxyStatusDTO;
import net.kick.bis.api.dto.NetworkProxyTestResultDTO;
import net.kick.bis.api.dto.SaveNetworkProxyRequestDTO;
import net.kick.bis.api.dto.TestNetworkProxyRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.network.model.valobj.NetworkProxySettings;
import net.kick.bis.domain.network.service.INetworkProxyService;
import net.kick.bis.trigger.http.converter.NetworkProxyDtoConverter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 全局 HTTP 代理设置接口。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：无本地状态；设置缓存与读写切换在 NetworkProxyService 中维护。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/network/proxy")
public class NetworkProxyController {

    @Autowired
    private INetworkProxyService networkProxyService;

    @Autowired
    private NetworkProxyDtoConverter dtoConverter;

    /**
     * 读取当前代理设置。
     *
     * @return 开关、主机与端口；不会失败
     * 副作用：只读内存缓存，首次调用可能读一次 app_config
     */
    @GetMapping
    public Response<NetworkProxyStatusDTO> get() {
        return Response.success(dtoConverter.toStatusDTO(networkProxyService.settings()));
    }

    /**
     * 保存代理设置。
     *
     * @param requestDTO 含 enabled、host、port
     * @return 保存后的设置；参数缺失或地址非法返回 0002
     * 副作用：写 app_config，并刷新内存中的代理缓存
     */
    @PostMapping
    public Response<NetworkProxyStatusDTO> save(@RequestBody SaveNetworkProxyRequestDTO requestDTO) {
        if (requestDTO == null || requestDTO.getEnabled() == null) {
            return Response.error("0002", "请指定代理开关");
        }
        boolean enabled = requestDTO.getEnabled();
        String host = StringUtils.trimToEmpty(requestDTO.getHost());
        Integer port = requestDTO.getPort();

        // 关闭状态允许省略地址与端口，统一落为默认值，方便用户下次直接开启
        if (!enabled) {
            if (host.isBlank()) {
                host = NetworkProxySettings.DEFAULT_HOST;
            }
            if (port == null) {
                port = NetworkProxySettings.DEFAULT_PORT;
            }
        } else if (host.isBlank() || port == null) {
            return Response.error("0002", "开启代理前请填写主机与端口");
        }

        NetworkProxySettings settings = NetworkProxySettings.builder()
                .enabled(enabled)
                .host(host)
                .port(port)
                .build();
        if (!settings.isValid()) {
            return Response.error("0002", "代理主机不合法，端口必须在 1-65535 之间");
        }
        return Response.success(dtoConverter.toStatusDTO(networkProxyService.save(settings)));
    }

    /**
     * 测试候选代理是否能连通；测试不会修改已保存设置。
     *
     * @param requestDTO 含 host、port
     * @return 测试结果；主机或端口缺失/非法返回 0002
     * 副作用：向测试地址发起一次 HTTPS 请求
     */
    @PostMapping("/test")
    public Response<NetworkProxyTestResultDTO> test(
            @RequestBody TestNetworkProxyRequestDTO requestDTO) {
        String host = requestDTO == null ? "" : StringUtils.trimToEmpty(requestDTO.getHost());
        Integer port = requestDTO == null ? null : requestDTO.getPort();
        if (host.isBlank() || port == null) {
            return Response.error("0002", "请填写要测试的代理主机与端口");
        }
        NetworkProxySettings settings = NetworkProxySettings.builder()
                .enabled(true)
                .host(host)
                .port(port)
                .build();
        if (!settings.isValid()) {
            return Response.error("0002", "代理主机不合法，端口必须在 1-65535 之间");
        }
        return Response.success(dtoConverter.toTestResultDTO(networkProxyService.test(settings)));
    }
}
