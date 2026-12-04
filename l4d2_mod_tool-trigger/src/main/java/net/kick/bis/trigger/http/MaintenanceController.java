package net.kick.bis.trigger.http;

/*
 * 文件职责：数据清理的 HTTP 接口：扫描残留与按类别清理。
 * 所属层：trigger / 接口层，只做参数校验与结果映射。
 * 关键依赖：domain.maintenance 的 IMaintenanceService、MaintenanceDtoConverter。
 * 数据流：设置页 → scan 预览 → 用户勾选 → clean 执行。
 */

import net.kick.bis.api.dto.MaintenanceCleanRequestDTO;
import net.kick.bis.api.dto.MaintenanceCleanResultDTO;
import net.kick.bis.api.dto.MaintenanceScanResultDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.maintenance.service.IMaintenanceService;
import net.kick.bis.trigger.http.converter.MaintenanceDtoConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 数据清理接口。
 *
 * <p>只清理逻辑删除行、下载与快照临时文件、回收站条目；
 * 正式快照与启用中的 Mod 不在清理范围内。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：本类无状态；清理操作由领域服务保证幂等，前端以按钮置忙方式避免重复提交。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/maintenance")
public class MaintenanceController {

    @Autowired
    private IMaintenanceService maintenanceService;

    @Autowired
    private MaintenanceDtoConverter dtoConverter;

    /**
     * 扫描可清理的残留。
     *
     * @return 分类汇总与合计；只读，不修改数据
     * 副作用：读数据库行数与数据目录体积
     */
    @GetMapping("/scan")
    public Response<MaintenanceScanResultDTO> scan() {
        return Response.success(dtoConverter.toScanResultDTO(maintenanceService.scan()));
    }

    /**
     * 按类别清理。
     *
     * @param requestDTO 含 categories；为空时返回 0002，避免无意义调用
     * @return 逐类清理结果；某类失败会出现在 failures 中，不影响其它类
     * 副作用：物理删除数据库行并 VACUUM、删除临时文件、彻底删除回收站条目
     */
    @PostMapping("/clean")
    public Response<MaintenanceCleanResultDTO> clean(@RequestBody MaintenanceCleanRequestDTO requestDTO) {
        List<String> categories = requestDTO == null ? null : requestDTO.getCategories();
        if (categories == null || categories.isEmpty()) {
            return Response.error("0002", "请选择要清理的类别");
        }
        return Response.success(dtoConverter.toCleanResultDTO(maintenanceService.clean(categories)));
    }
}
