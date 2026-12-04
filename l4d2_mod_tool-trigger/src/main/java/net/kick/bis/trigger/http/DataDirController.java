package net.kick.bis.trigger.http;

/*
 * 文件职责：数据目录管理接口，查询当前布局与登记/取消切换请求。
 * 所属层：trigger / 接口层（Spring MVC Controller），不承载迁移逻辑。
 * 关键依赖：domain 的 IDataDirService 与 DataDirDtoConverter。
 * 数据流：请求 DTO → 领域服务登记请求 → 下次启动由 DataDirBootstrap 完成迁移。
 */

import net.kick.bis.api.dto.ChangeDataDirRequestDTO;
import net.kick.bis.api.dto.DataDirResponseDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.dataDir.service.IDataDirService;
import net.kick.bis.trigger.http.converter.DataDirDtoConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * 数据目录 HTTP 接口。
 *
 * <p>生命周期：Spring 单例 Bean，无请求级状态。
 * 线程安全：本类无可变字段；并发切换请求以最后一次写入为准。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/dataDir")
public class DataDirController {

    @Autowired
    private IDataDirService dataDirService;

    @Autowired
    private DataDirDtoConverter dtoConverter;

    /**
     * 当前数据目录状态。
     *
     * @return 路径、模式、占用体积与待生效请求
     * 副作用：只读目录（统计体积）
     */
    @GetMapping
    public Response<DataDirResponseDTO> get() {
        return Response.success(dtoConverter.toResponseDTO(dataDirService.status()));
    }

    /**
     * 登记切换请求：重启后把数据迁移到目标目录。
     *
     * @param requestDTO 含 path；留空表示恢复默认目录
     * @return 成功返回 true；目标目录非法或不可写返回 0002
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007
     * 副作用：写默认目录下的 data-dir-pending.txt，不立即移动数据
     */
    @PostMapping("/change")
    public Response<Boolean> change(@RequestBody ChangeDataDirRequestDTO requestDTO) throws IOException {
        String path = requestDTO == null ? null : requestDTO.getPath();
        dataDirService.requestChange(path);
        return Response.success(true);
    }

    /**
     * 取消待生效的切换请求。
     *
     * @return 是否确实取消了请求
     * 副作用：删除 data-dir-pending.txt
     */
    @PostMapping("/cancel")
    public Response<Boolean> cancel() throws IOException {
        return Response.success(dataDirService.cancelPendingChange());
    }
}
