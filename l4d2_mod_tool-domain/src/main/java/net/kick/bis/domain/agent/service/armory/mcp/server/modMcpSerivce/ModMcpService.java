package net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.converter.ModMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj.McpModEntity;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.service.IModManageService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Objects;

/*
 * 文件职责：Mod 查询类 AI 工具（@Tool 方法，走 local 通道进程内调用）。
 * 数据来源：IConfigStore 读取用户已配置的 addons 目录 → IModManageService 扫描列表 → ModMcpConverter 转精简视图。
 * 说明：addons 路径不让模型填写，由程序从配置读取，避免模型编造本机路径、新手用户也不会知道路径。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModMcpService {

    private final IModManageService modManageService;
    private final IConfigStore configStore;

    /**
     * 查询本机已安装的全部 Mod。
     *
     * @return 精简后的 Mod 列表；没有 Mod 时返回空列表
     * 异常：未配置游戏目录或目录不存在时抛 IllegalStateException，message 会作为工具错误结果回传给模型，
     *      文案需引导模型用 getConfig / saveGameDir 自行把配置修正过来
     * 副作用：只读；缓存未命中时会解析 VPK 并把解析结果写入 mod_meta 表
     */
    @Tool(name = "listMods",
            description = "查询玩家本机已安装的全部求生之路2 Mod 列表（含启用、禁用和创意工坊），"
                    + "返回每个 Mod 的文件名、标题、位置、大小、标签等摘要。"
                    + "用户问『我装了哪些 Mod』或需要确认某个 Mod 的文件名时调用。"
                    + "如果返回未设置游戏目录或目录不存在的错误，先向用户询问 Left 4 Dead 2 游戏根目录，"
                    + "调用 saveGameDir 保存（可用 getConfig 确认当前配置）后重新调用本工具。")
    public List<McpModEntity> listMods(@ToolParam(description = "addons 目录绝对路径") String addonDir) {
//        String addonDir = configStore.get().getAddonDir();
        if (addonDir == null || addonDir.isBlank()) {
            throw new IllegalStateException("还没有设置游戏目录：请向用户询问 Left 4 Dead 2 游戏根目录"
                    + "（Steam 库中 Left 4 Dead 2 的安装文件夹），调用 saveGameDir 保存后再重新调用 listMods");
        }
        Path path = Paths.get(addonDir);
        if (!Files.isDirectory(path)) {
            throw new IllegalStateException("配置的 addons 目录不存在：" + addonDir
                    + "。游戏目录可能已失效：请调用 getConfig 确认当前 gameDir，"
                    + "让用户重新提供游戏目录后调用 saveGameDir 更新并重试");
        }

        List<ModEntity> modEntities = modManageService.listMods(addonDir);
        if (modEntities == null || modEntities.isEmpty()) {
            return List.of();
        }
        List<McpModEntity> result = modEntities.stream()
                .filter(Objects::nonNull)
                .map(ModMcpConverter::toMcpModEntity)
                .toList();
        return result;
    }
}