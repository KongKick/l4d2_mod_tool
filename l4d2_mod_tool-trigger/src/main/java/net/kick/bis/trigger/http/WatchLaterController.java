package net.kick.bis.trigger.http;

/*
 * 文件职责：创意工坊「稍后再看」接口：列表、加入/刷新快照、移出、清空。
 * 所属层：trigger / 接口层，只做参数校验，领域模型与 DTO 的转换交给 WatchLaterDtoConverter。
 * 关键依赖：domain.watchLater 的 IWatchLaterService。
 * 数据流：前端 → 本接口 → WatchLaterService → SQLite watch_later 表；不发起任何工坊网络请求。
 */

import net.kick.bis.api.dto.WatchLaterIdRequestDTO;
import net.kick.bis.api.dto.WatchLaterItemDTO;
import net.kick.bis.api.dto.WatchLaterListDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.watchLater.service.IWatchLaterService;
import net.kick.bis.trigger.http.converter.WatchLaterDtoConverter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 稍后再看接口。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：本类无状态；写操作由 SQLite 单连接串行化。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/workshop/watch-later")
public class WatchLaterController {

    @Autowired
    private IWatchLaterService watchLaterService;

    @Autowired
    private WatchLaterDtoConverter dtoConverter;

    /**
     * 读取全部稍后再看条目。
     *
     * @return 条目列表（按加入时间倒序）与总数
     * 异常：由全局异常处理器统一转换
     * 副作用：只读 watch_later 表
     */
    @GetMapping
    public Response<WatchLaterListDTO> list() {
        return Response.success(dtoConverter.toListDTO(watchLaterService.list()));
    }

    /**
     * 加入稍后再看；已存在时只刷新快照，保留原加入时间。
     *
     * @param requestDTO 含 publishedFileId（必填）与标题/封面/作者/统计等快照字段
     * @return 保存后的条目；ID 为空或不合法返回 0002
     * 异常：IllegalArgumentException 转 0002，其余由全局处理器转换
     * 副作用：写入或恢复 watch_later 表的一行
     */
    @PostMapping
    public Response<WatchLaterItemDTO> add(@RequestBody WatchLaterItemDTO requestDTO) {
        if (requestDTO == null || StringUtils.isBlank(requestDTO.getPublishedFileId())) {
            return Response.error("0002", "缺少工坊 ID");
        }
        return Response.success(dtoConverter.toDTO(
                watchLaterService.add(dtoConverter.toItem(requestDTO))));
    }

    /**
     * 按工坊 ID 移出稍后再看。
     *
     * @param requestDTO 只需 publishedFileId
     * @return 成功返回 true；ID 为空返回 0002
     * 异常：由全局异常处理器统一转换
     * 副作用：逻辑删除 watch_later 表中的对应行（不存在时静默成功）
     */
    @PostMapping("/delete")
    public Response<Boolean> delete(@RequestBody WatchLaterIdRequestDTO requestDTO) {
        if (requestDTO == null || StringUtils.isBlank(requestDTO.getPublishedFileId())) {
            return Response.error("0002", "缺少工坊 ID");
        }
        return Response.success(watchLaterService.remove(requestDTO.getPublishedFileId()));
    }

    /**
     * 清空稍后再看。
     *
     * @return 实际移出的条数
     * 异常：由全局异常处理器统一转换
     * 副作用：逻辑删除 watch_later 表全部未删除行
     */
    @PostMapping("/clear")
    public Response<Integer> clear() {
        return Response.success(watchLaterService.clear());
    }
}