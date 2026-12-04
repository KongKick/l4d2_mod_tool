package net.kick.bis.trigger.http;

/*
 * 文件职责：工具箱「模型面数检测」接口，统计 addons 与 workshop 下每个 VPK 内模型的顶点数/三角面数。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain.mod 的 ModelStatsService（VVD/VTX 解析）与 AddonDirResolver（addons 目录解析）。
 * 数据流：GET 请求 → 校验 addons 目录 → ModelStatsService.scan（解析 VPK 内 .mdl/.vvd/.dx90.vtx）→ ModelStatsResultDTO。
 */

import net.kick.bis.api.dto.ModelStatsResultDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.mod.model.valobj.ModelStatsResult;
import net.kick.bis.domain.mod.service.IModelStatsService;
import net.kick.bis.trigger.http.converter.ModelStatsDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工具箱：模型面数检测。
 *
 * <p>生命周期：Spring 单例 Bean，构造器注入。
 * 线程安全：无本地可变状态；每次扫描内部自建固定大小线程池并在结束时关闭。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/tools/model-stats")
public class ModelStatsController {

    @Autowired
    private IModelStatsService modelStatsService;

    @Autowired
    private AddonDirResolver addonDirResolver;

    @Autowired
    private ModelStatsDtoConverter modelStatsDtoConverter;

    /**
     * 扫描全部已启用 Mod 的模型面数。
     *
     * @return 汇总与逐 Mod 明细；未配置 addons 目录返回 0006，参数非法返回 0002，执行异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：只读磁盘；内部创建临时线程池（最多 4 线程）并行解析，结束后 shutdownNow
     */
    @GetMapping("/scan")
    public Response<ModelStatsResultDTO> scan() {
        String addonDir = addonDirResolver.require().toString();
        ModelStatsResult modelStatsResult = modelStatsService.scan(addonDir);
        return Response.success(modelStatsDtoConverter.toDTO(modelStatsResult));
    }
}
