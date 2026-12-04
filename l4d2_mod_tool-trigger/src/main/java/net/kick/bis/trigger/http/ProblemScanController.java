package net.kick.bis.trigger.http;

/*
 * 文件职责：工具箱「问题 Mod 查找」接口，基于二分法逐步禁用一半 Mod，配合用户反馈定位冲突 Mod。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain 的 IProblemScanService（会话与文件移动）与 AddonDirResolver / IConfigStore（addons 目录配置）。
 * 数据流：会话状态持久化在 SQLite 的 problem_scan_session / problem_scan_item；请求驱动「开始/提交反馈/恢复/启动游戏」，
 *         服务层通过在 addons 根目录与 disabled/ 之间移动 VPK 来实现启用/禁用。
 */

import net.kick.bis.api.dto.ProblemScanSessionDTO;
import net.kick.bis.api.dto.ProblemScanSubmitRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;
import net.kick.bis.domain.problemScan.service.IProblemScanService;
import net.kick.bis.trigger.http.converter.ProblemScanDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Paths;

/**
 * 工具箱：问题 Mod 查找（二分法）。
 *
 * <p>生命周期：Spring 单例 Bean，构造器注入。
 * 线程安全：本类无状态，但查找会话是跨请求的全局磁盘状态；ProblemScanService 未加锁，
 * 并发提交同一会话可能互相覆盖文件状态。
 *
 * <p>持有的可变状态：无（状态在 SQLite 会话表与 addons 目录）。
 */
@RestController
@RequestMapping("/api/v1/tools/problem-scan")
public class ProblemScanController {

    @Autowired
    private IProblemScanService problemScanService;

    @Autowired
    private AddonDirResolver addonDirResolver;

    @Autowired
    private IConfigStore configStore;

    @Autowired
    private ProblemScanDtoConverter dtoConverter;

    /**
     * 读取当前查找会话（不存在的会话返回 status=none 的空会话）。
     *
     * @return 会话状态快照
     * 异常：服务层内部已捕获读取异常并回填 message，不向外抛出
     * 副作用：只读 problem_scan_session / problem_scan_item
     */
    @GetMapping("/session")
    public Response<ProblemScanSessionDTO> session() {
        return Response.success(dtoConverter.toProblemScanSessionDTO(problemScanService.getSession()));
    }

    /**
     * 开始查找：收集已启用的根目录 Mod，校验文件状态后执行第一轮二分（前半禁用）。
     *
     * @return 首轮会话；未配置目录返回 0006；已有进行中会话/没有可用 Mod 返回 0002；其他异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：写入或覆盖排查会话表，并移动 addons 下的 VPK 文件到 disabled/
     */
    @PostMapping("/start")
    public Response<ProblemScanSessionDTO> start() {
        String addonDir = addonDirResolver.require().toString();
        return Response.success(dtoConverter.toProblemScanSessionDTO(problemScanService.start(addonDir)));
    }

    /**
     * 提交本轮测试反馈（still_exists / gone），按反馈缩小候选集并进入下一轮。
     *
     * @param requestDTO 请求体，result 取值为 still_exists（仍有问题）或 gone（已恢复正常）
     * @return 新会话；会话不存在/未激活/目录不一致/结果非法返回 0002，其他异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：移动 addons 下 VPK（恢复原状后重新禁用一半）；只剩一个可疑项时恢复原状并删除会话文件
     */
    // TODO(重构): 「当前 addons 目录必须与会话 rootDir 一致」属于业务一致性规则，却写在 Controller 里，并且与 ProblemScanService 内的路径校验重复；建议下沉到服务层并在同一临界区内完成检查+切换。
    @PostMapping("/submit")
    public Response<ProblemScanSessionDTO> submit(@RequestBody ProblemScanSubmitRequestDTO requestDTO) {
        ProblemScanSession current = problemScanService.getSession();
        String addonDir = configStore.get().getAddonDir();
        if (current.isActive() && StringUtils.isNotBlank(addonDir) && !samePath(addonDir, current.getRootDir())) {
            return Response.error("0002", "当前 addons 目录与查找会话不一致");
        }
        return Response.success(dtoConverter.toProblemScanSessionDTO(
                problemScanService.submit(
                        requestDTO == null ? null : requestDTO.getResult())
        ));
    }

    /**
     * 退出查找：把所有 Mod 恢复为原始启用状态并删除会话文件。
     *
     * @return 恢复后的会话（status=restored）；没有会话时返回空会话；失败返回 0002 / UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：移动 addons 下 VPK 恢复原始位置，逻辑删除排查会话
     */
    @PostMapping("/restore")
    public Response<ProblemScanSessionDTO> restore() {
        return Response.success(dtoConverter.toProblemScanSessionDTO(problemScanService.restore()));
    }

    /**
     * 通过 steam:// 协议启动 L4D2（AppID 550）。
     *
     * @return 启动命令是否成功发起
     * 异常：InternalIOException 等被包装为 IllegalStateException 后由全局处理器转 0002
     * 副作用：启动外部操作系统进程，不修改 Mod 文件
     */
    @PostMapping("/launch")
    public Response<Boolean> launch() {
        return Response.success(problemScanService.launchGame());
    }

    private boolean samePath(String left, String right) {
        try {
            return Paths.get(left).toAbsolutePath().normalize()
                    .equals(Paths.get(right).toAbsolutePath().normalize());
        } catch (Exception e) {
            return false;
        }
    }
}
