package net.kick.bis.trigger.http;

/*
 * 文件职责：工坊图片代理接口，给前端 <img> 提供可直接访问的二进制响应。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain.workshop 的 IWorkshopImageService。
 * 数据流：GET /api/v1/workshop/image?url= → 领域服务按来源抓取（Steam 优选 IP / ZHR 直连）→ 图片字节 + 缓存头。
 */

import net.kick.bis.domain.workshop.model.valobj.WorkshopImage;
import net.kick.bis.domain.workshop.service.IWorkshopImageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

/**
 * 工坊图片代理：浏览器缓存 1 小时，减少重复请求。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：无本地状态。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/workshop")
public class WorkshopImageController {

    @Autowired
    private IWorkshopImageService workshopImageService;

    /**
     * 读取一张工坊图片。
     *
     * @param url 图片地址（需 URL 编码）：Steam CDN 或 ZHR 图片加速器
     * @return 图片二进制；地址非法由全局处理器转 0002，上游失败转 0007
     * 副作用：发起一次图片 HTTP 请求
     */
    @GetMapping("/image")
    public ResponseEntity<byte[]> image(@RequestParam String url) {
        WorkshopImage image = workshopImageService.load(url);
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(image.getContentType());
        } catch (Exception e) {
            mediaType = MediaType.IMAGE_JPEG;
        }
        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                .contentLength(image.getData().length)
                .body(image.getData());
    }
}
