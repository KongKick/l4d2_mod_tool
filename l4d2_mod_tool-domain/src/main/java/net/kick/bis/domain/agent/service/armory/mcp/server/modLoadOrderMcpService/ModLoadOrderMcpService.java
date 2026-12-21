package net.kick.bis.domain.agent.service.armory.mcp.server.modLoadOrderMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IModLoadOrderService 中适合 AI 调用的能力（读取加载顺序、按顺序重写 addonlist.txt）包装成 @Tool 方法。
 * 说明：renameEntry / removeEntry / insertEntry / findEntry 是启停、改名、删除、恢复时的内部维护动作，
 *      由 ModManageService / 回收站逻辑自动调用，不单独暴露给模型。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 modLoadOrderMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.modLoadOrderMcpService.valobj.McpModLoadOrder;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.model.valobj.ModLoadOrder;
import net.kick.bis.domain.mod.service.IModLoadOrderService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * addonlist.txt 加载顺序本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "加载顺序", summary = "读取并保存 addonlist.txt 的 Mod 加载顺序")
@Service
@RequiredArgsConstructor
public class ModLoadOrderMcpService {

    /** 返回给模型的条目数量上限 */
    private static final int MAX_NAMES = 300;

    private final IModLoadOrderService modLoadOrderService;
    private final IConfigStore configStore;

    /**
     * 读取当前 addonlist.txt 加载顺序。
     */
    @Tool(name = "getModLoadOrder",
            description = "读取游戏 addonlist.txt 的加载顺序：返回文件是否存在、条目总数与按顺序排列的文件名列表（最多前 300 个，"
                    + "超出标记 namesTruncated；文件中的旧记录/已禁用条目也可能保留）。只读。"
                    + "用户问『Mod 加载顺序是什么』或准备调整加载顺序前调用。")
    public McpModLoadOrder getModLoadOrder() {
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ModLoadOrder order = modLoadOrderService.read(addonDir.toString());
            log.info("[Tool] getModLoadOrder exists={}, count={}",
                    order == null ? null : order.isExists(),
                    order == null || order.getNames() == null ? 0 : order.getNames().size());
            return toView(order);
        } catch (IOException e) {
            throw new IllegalStateException("读取 addonlist.txt 失败：" + message(e), e);
        }
    }

    /**
     * 按给定顺序重写 addonlist.txt。
     */
    @Tool(name = "saveModLoadOrder",
            description = "按给定顺序重写 addonlist.txt 以调整 Mod 加载顺序：已有条目保留原启用值（0/1）与位置随新顺序重排，新条目写为启用；"
                    + "请求中未出现但仍存在于 addons 根目录或 workshop 的有效条目会追加到末尾；已失效条目（文件已删除或只在 disabled）会被丢弃。"
                    + "高风险写操作：仅在用户明确要求调整加载顺序时调用；fileNames 应传入用户确认的完整顺序列表（先 getModLoadOrder / listMods 查看当前状态），"
                    + "写回后返回最新的 addonlist 内容。")
    public McpModLoadOrder saveModLoadOrder(
            @ToolParam(description = "目标加载顺序的 VPK 文件名列表（每个都含 .vpk，仅文件名不带路径），按从先到后的顺序排列")
            List<String> fileNames) {
        if (fileNames == null || fileNames.isEmpty()) {
            throw new IllegalArgumentException("fileNames 不能为空，请传入目标加载顺序的文件名列表");
        }
        List<String> names = new ArrayList<>();
        for (String name : fileNames) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("fileNames 中不能包含空文件名");
            }
            names.add(name.trim());
        }
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            modLoadOrderService.save(addonDir.toString(), names);
            ModLoadOrder updated = modLoadOrderService.read(addonDir.toString());
            log.info("[Tool] saveModLoadOrder count={}", names.size());
            return toView(updated);
        } catch (IOException e) {
            throw new IllegalStateException("写入 addonlist.txt 失败：" + message(e), e);
        }
    }

    private static McpModLoadOrder toView(ModLoadOrder order) {
        if (order == null) {
            return McpModLoadOrder.builder().build();
        }
        List<String> all = order.getNames() == null ? List.of() : order.getNames().stream()
                .filter(Objects::nonNull)
                .toList();
        List<String> names = all.size() > MAX_NAMES ? new ArrayList<>(all.subList(0, MAX_NAMES)) : new ArrayList<>(all);
        return McpModLoadOrder.builder()
                .exists(order.isExists())
                .totalCount(all.size())
                .namesTruncated(all.size() > names.size())
                .names(names)
                .build();
    }

    private static String message(IOException e) {
        return e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
    }
}