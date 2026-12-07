package net.kick.bis.trigger.http;

/*
 * 文件职责：版本检查接口：读取后端启动时自动检查的结果，或手动触发一次检查。
 * 所属层：trigger / 接口层，只做参数校验与结果映射。
 * 关键依赖：domain.update 的 IUpdateService、UpdateDtoConverter。
 * 数据流：启动子线程 → UpdateService.check() 写缓存 → 前端 GET /check 读取；按钮触发时 POST /refresh。
 */

import net.kick.bis.api.dto.UpdateCheckResultDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.service.IUpdateService;
import net.kick.bis.trigger.http.converter.UpdateDtoConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 版本检查接口。
 *
 * <p>检查本身由后端发起，避免前端直连 GitHub 受 WebView 网络策略影响；
 * 接口只返回版本号，是否「比自己新」由前端比较。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：无本地状态；并发请求由 UpdateService 内部 CAS 串行化。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/update")
public class UpdateController {

    @Autowired
    private IUpdateService updateService;

    @Autowired
    private UpdateDtoConverter dtoConverter;

    /**
     * 读取最近一次检查结果（不发起网络请求）。
     *
     * @return 检查结果；后端刚启动、子线程尚未完成时 state 为 pending
     * 副作用：无
     */
    @GetMapping("/check")
    public Response<UpdateCheckResultDTO> getCheckResult() {
        return Response.success(dtoConverter.toResultDTO(updateService.current()));
    }

    /**
     * 立即触发一次检查（用户点击刷新按钮时调用）。
     *
     * <p>同步等待结果，最长约 8 秒（内部请求超时）；超时不会抛异常，返回 error 状态。
     *
     * @return 本次检查结果
     * 副作用：发起一次 HTTPS 请求并更新内存缓存
     */
    @PostMapping("/refresh")
    public Response<UpdateCheckResultDTO> refresh() {
        UpdateCheckResult result = updateService.check();
        return Response.success(dtoConverter.toResultDTO(result));
    }
}
