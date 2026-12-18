package net.kick.bis.domain.agent.service.armory.mcp.server.support;

/*
 * 层次：AI Agent 本地工具公共支撑（l4d2_mod_tool-domain）。
 * 职责：让需要操作 addons 目录的工具统一从 IConfigStore 读取并校验目录；
 *      失败时抛出带引导文案的 IllegalStateException，其 message 会回传给模型。
 */

import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * AI 工具读取 addons 目录的统一入口。
 */
public final class AddonDirMcpSupport {

    private AddonDirMcpSupport() {
    }

    /**
     * 读取并校验配置中的 addons 目录。
     *
     * @param configStore 配置存储
     * @return 存在且为目录的 addons 路径
     * @throws IllegalStateException 未配置游戏目录或目录不存在；message 会引导模型调用 saveGameDir
     */
    public static Path requireAddonsDir(IConfigStore configStore) {
        Config config = configStore.get();
        String addonDir = config == null ? null : config.getAddonDir();
        if (addonDir == null || addonDir.isBlank()) {
            throw new IllegalStateException("还没有设置游戏目录：请向用户询问 Left 4 Dead 2 游戏根目录"
                    + "（Steam 库中 Left 4 Dead 2 的安装文件夹），调用 saveGameDir 保存后再重试");
        }
        Path path = Paths.get(addonDir);
        if (!Files.isDirectory(path)) {
            throw new IllegalStateException("配置的 addons 目录不存在：" + addonDir
                    + "。游戏目录可能已失效：请调用 getConfig 确认当前 gameDir，"
                    + "让用户重新提供游戏目录后调用 saveGameDir 更新并重试");
        }
        return path;
    }
}