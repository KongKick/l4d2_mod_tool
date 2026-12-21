package net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IConfigStore（软件配置读写）包装成 AI 可调用的 @Tool 方法，
 *      让助手能查询/修改游戏目录、启动程序与常规设置。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 configMcpService 配置。
 * 安全：翻译 API Key 明文不出现在返回值里，也不允许通过工具修改。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService.converter.ConfigMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService.valobj.McpConfig;
import net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService.valobj.McpConfigUpdate;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.types.common.GamePathSupport;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 软件配置类本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "软件配置", summary = "查询与修改游戏目录、启动程序、网络代理及工坊加速等设置")
@Service
@RequiredArgsConstructor
public class ConfigMcpService {

    private final IConfigStore configStore;

    /**
     * 查询当前配置。
     *
     * @return 脱敏后的当前配置视图
     */
    @Tool(name = "getConfig",
            description = "查询软件当前的配置：游戏根目录与 addons 目录、自定义启动程序、游戏目录历史、回收站保留天数、"
                    + "网络代理、工坊加速/数据源/DNS、工坊信息存储与更新检测、工坊翻译等设置。"
                    + "用户问『我的设置是什么』『游戏目录配置在哪』『为什么提示没设置游戏目录』时调用。")
    public McpConfig getConfig() {
        McpConfig result = ConfigMcpConverter.toMcpConfig(configStore.get());
        log.info("[Tool] getConfig gameDir={}", result == null ? null : result.getGameDir());
        return result;
    }

    /**
     * 设置游戏根目录：校验目录存在且含 left4dead2\addons，并自动派生 addons 目录保存。
     *
     * @param gameDir Left 4 Dead 2 游戏根目录绝对路径
     * @return 保存结果说明
     */
    @Tool(name = "saveGameDir",
            description = "设置求生之路2游戏根目录（例如 D:\\SteamLibrary\\steamapps\\common\\Left 4 Dead 2），"
                    + "程序会校验目录真实存在并包含 left4dead2\\addons 后保存，同时自动记录 addons 目录与历史。"
                    + "仅在用户告诉你游戏装在哪里或要求设置游戏目录时调用。")
    public String saveGameDir(
            @ToolParam(description = "Left 4 Dead 2 游戏根目录的绝对路径，例如 D:\\SteamLibrary\\steamapps\\common\\Left 4 Dead 2")
            String gameDir) {
        if (gameDir == null || gameDir.isBlank()) {
            throw new IllegalArgumentException("游戏目录路径不能为空");
        }
        Path gameRoot = GamePathSupport.toAbsolutePath(gameDir);
        if (gameRoot == null) {
            throw new IllegalArgumentException("游戏目录路径非法：" + gameDir);
        }
        if (!Files.isDirectory(gameRoot)) {
            throw new IllegalArgumentException("游戏目录不存在：" + gameRoot);
        }
        Path addonsDir = GamePathSupport.resolveAddons(gameRoot);
        if (addonsDir == null || !Files.isDirectory(addonsDir)) {
            throw new IllegalArgumentException("所选目录不是 Left 4 Dead 2 游戏根目录，未找到 Mod 目录：" + addonsDir);
        }
        configStore.saveGameDirSelection(gameRoot.toString(), addonsDir.toString());
        log.info("[Tool] saveGameDir gameDir={}, addonDir={}", gameRoot, addonsDir);
        return "已保存游戏目录：" + gameRoot + "；addons 目录：" + addonsDir + "。现在可以查询已安装的 Mod 了。";
    }

    /**
     * 设置自定义启动程序；传空表示恢复自动识别。
     *
     * @param path 启动程序路径（.exe 或 .bat），空字符串表示恢复自动识别
     * @return 保存结果说明
     */
    @Tool(name = "saveGameExe",
            description = "设置自定义的游戏启动程序（必须是当前游戏根目录内真实存在的 .exe 或 .bat 文件）；"
                    + "传空字符串表示恢复自动识别 left4dead2.exe。仅在用户明确要求更换启动程序或使用启动脚本时调用。")
    public String saveGameExe(
            @ToolParam(description = "启动程序绝对路径（.exe 或 .bat 文件），传空字符串表示恢复自动识别")
            String path) {
        if (path == null || path.isBlank()) {
            configStore.saveGameExeSelection("");
            log.info("[Tool] saveGameExe reset to auto");
            return "已恢复为自动识别游戏主程序 left4dead2.exe。";
        }
        Config current = configStore.get();
        if (current == null || current.getGameDir() == null || current.getGameDir().isBlank()) {
            throw new IllegalStateException("还没有设置游戏根目录，请先设置游戏目录再选择启动程序");
        }
        if (!GamePathSupport.isLaunchableFile(path)) {
            throw new IllegalArgumentException("请选择真实存在的 .exe 或 .bat 启动程序：" + path);
        }
        if (!GamePathSupport.isUnderDirectory(current.getGameDir(), path)) {
            throw new IllegalArgumentException("启动程序必须位于当前游戏根目录内：" + path);
        }
        Path launcher = GamePathSupport.toAbsolutePath(path);
        if (launcher == null) {
            throw new IllegalArgumentException("启动程序路径非法：" + path);
        }
        configStore.saveGameExeSelection(launcher.toString());
        log.info("[Tool] saveGameExe path={}", launcher);
        return "已保存自定义启动程序：" + launcher;
    }

    /**
     * 删除一条游戏目录历史记录。
     *
     * @param path 历史记录中的游戏目录路径
     * @return 删除结果说明
     */
    @Tool(name = "removeGameDirHistory",
            description = "删除一条游戏目录历史记录（当前正在使用的游戏目录不能删除）。"
                    + "用户要求清理历史游戏目录记录时调用，路径取自 getConfig 返回的 gameDirHistory。")
    public String removeGameDirHistory(
            @ToolParam(description = "要删除的历史游戏目录路径，来自 getConfig 返回的 gameDirHistory 列表")
            String path) {
        configStore.removeGameDirHistoryEntry(path);
        log.info("[Tool] removeGameDirHistory path={}", path);
        return "已删除游戏目录历史记录：" + path;
    }

    /**
     * 修改常规设置：只修改传入的非空字段，其余保持原值。
     *
     * @param update 局部配置更新请求
     * @return 更新结果说明
     */
    @Tool(name = "updateConfig",
            description = "修改软件的常规设置（回收站保留天数、网络代理、工坊优选 IP / 数据源 / DNS、工坊信息存储与更新检测、"
                    + "工坊翻译等）。只传需要修改的字段，没传的字段保持原值不变。"
                    + "仅在用户明确要求修改某项设置时调用，修改前可先用 getConfig 确认当前值。")
    public String updateConfig(McpConfigUpdate update) {
        if (update == null || !update.hasAnyValue()) {
            throw new IllegalArgumentException("没有传入任何需要修改的配置项");
        }
        if (update.getWorkshopIpMode() != null
                && !"auto".equalsIgnoreCase(update.getWorkshopIpMode())
                && !"manual".equalsIgnoreCase(update.getWorkshopIpMode())) {
            throw new IllegalArgumentException("workshopIpMode 只能是 auto 或 manual");
        }
        if (update.getNetworkProxyPort() != null
                && (update.getNetworkProxyPort() < 1 || update.getNetworkProxyPort() > 65535)) {
            throw new IllegalArgumentException("networkProxyPort 必须在 1~65535 之间");
        }
        if (update.getRecycleRetentionDays() != null && update.getRecycleRetentionDays() < 0) {
            throw new IllegalArgumentException("recycleRetentionDays 不能小于 0");
        }
        configStore.save(ConfigMcpConverter.toConfig(update));
        log.info("[Tool] updateConfig keys={}", update);
        return "配置已保存，可调用 getConfig 查看最新配置。";
    }
}