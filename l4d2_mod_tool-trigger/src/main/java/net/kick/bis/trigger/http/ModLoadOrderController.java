package net.kick.bis.trigger.http;

/*
 * 文件职责：Mod 加载顺序接口，读取/保存 addons 目录上一级的 addonlist.txt。
 * 所属层：trigger / 接口层（Spring MVC Controller），不承载文件格式与编码规则。
 * 关键依赖：domain 的 IModLoadOrderService、AddonDirResolver 与 ModDtoConverter。
 * 数据流：请求 DTO → 领域服务读写 addonlist.txt → 统一 Response 返回。
 */

import net.kick.bis.api.dto.ModLoadOrderResponseDTO;
import net.kick.bis.api.dto.SaveModLoadOrderRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.mod.service.IModLoadOrderService;
import net.kick.bis.trigger.http.converter.ModDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

/**
 * Mod 加载顺序 HTTP 接口。
 *
 * <p>生命周期：Spring 单例 Bean（@RestController），无请求级状态。
 * <p>线程安全：本类无可变字段；addonlist.txt 的并发写入由领域服务的临时文件 + 原子替换兜底。
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/mods/load-order")
public class ModLoadOrderController {

    @Autowired
    private IModLoadOrderService modLoadOrderService;

    @Autowired
    private AddonDirResolver addonDirResolver;

    @Autowired
    private ModDtoConverter modDtoConverter;

    /**
     * 读取当前加载顺序。
     *
     * @return addonlist.txt 是否存在与条目顺序；未配置 addons 目录返回 0006
     * 异常：IOException 由全局处理器转换为 0007
     * 副作用：只读磁盘，不修改文件
     */
    @GetMapping
    public Response<ModLoadOrderResponseDTO> get() throws IOException {
        String addonDir = addonDirResolver.require().toString();
        return Response.success(modDtoConverter.toModLoadOrderDTO(modLoadOrderService.read(addonDir)));
    }

    /**
     * 保存加载顺序：按给定顺序重写 addonlist.txt，失效条目会被清理。
     *
     * @param requestDTO 含 fileNames，按目标顺序排列；为空返回 0002
     * @return 成功返回 true
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007
     * 副作用：写入（必要时新建）addons 上一级的 addonlist.txt，保留原文件编码
     */
    @PostMapping
    public Response<Boolean> save(@RequestBody SaveModLoadOrderRequestDTO requestDTO) throws IOException {
        String addonDir = addonDirResolver.require().toString();
        List<String> fileNames = requestDTO == null ? null : requestDTO.getFileNames();
        if (fileNames == null || fileNames.isEmpty()) {
            return Response.error("0002", "加载顺序为空");
        }
        modLoadOrderService.save(addonDir, fileNames);
        return Response.success(true);
    }
}
