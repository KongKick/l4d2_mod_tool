package net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 ISprayService（图片 → 居中裁剪方形 → VTF/VMT）的导出与安装包装成 AI 可调用的 @Tool 方法。
 * 不暴露：preview() 返回整张图片的 base64 data URL（最大 25MB），数据量不适合进入模型上下文，仅保留给前端预览；
 *        图片尺寸/宽高/内容判断交给导出工具内部校验即可。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 sprayMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService.converter.SprayMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService.valobj.McpSprayExportResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.sprayMcpService.valobj.McpSprayInstallResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.spray.model.valobj.SprayExportResult;
import net.kick.bis.domain.spray.model.valobj.SprayInstallResult;
import net.kick.bis.domain.spray.service.ISprayService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;

/**
 * 喷漆制作本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "喷漆制作", summary = "导出喷漆文件或安装喷漆到 addons 目录")
@Service
@RequiredArgsConstructor
public class SprayMcpService {

    private final ISprayService sprayService;
    private final IConfigStore configStore;

    /**
     * 导出 VTF/VMT 到指定文件夹。
     */
    @Tool(name = "exportSpray",
            description = "把本地图片（PNG / JPG / BMP / GIF，≤25MB）居中裁剪为正方形并生成 Source 引擎喷漆贴图与材质，导出到已存在的 targetDir："
                    + "写入两个文件 <name>.vtf 与 <name>.vmt，重名时自动追加 (1) 序号，不覆盖已有文件。"
                    + "size 只支持 64 / 128 / 256 / 512 / 1024（喷漆常用 256）；name 仅保留字母数字下划线连字符，其他字符替换为下划线。"
                    + "写操作：仅在用户明确要求导出喷漆文件且给出图片路径与目标目录时调用；sourcePath 与 targetDir 必须是用户提供的绝对路径。")
    public McpSprayExportResult exportSpray(
            @ToolParam(description = "源图片绝对路径（PNG / JPG / BMP / GIF，≤25MB）")
            String sourcePath,
            @ToolParam(description = "输出边长像素：64 / 128 / 256 / 512 / 1024（常用 256）")
            Integer size,
            @ToolParam(description = "纹理名（仅保留字母数字 _ -，最长 64 字符）")
            String name,
            @ToolParam(description = "已存在的导出目录绝对路径")
            String targetDir) {
        requireNotBlank(sourcePath, "sourcePath");
        requireNotBlank(name, "name");
        requireNotBlank(targetDir, "targetDir");
        if (size == null) {
            throw new IllegalArgumentException("size 不能为空：只支持 64 / 128 / 256 / 512 / 1024");
        }
        try {
            SprayExportResult result = sprayService.export(sourcePath.trim(), size, name.trim(), targetDir.trim());
            log.info("[Tool] exportSpray size={}, outputDir={}, fileName={}", size,
                    result == null ? null : result.getOutputDir(),
                    result == null ? null : result.getFileName());
            return SprayMcpConverter.toExportResult(result);
        } catch (IOException e) {
            throw wrap("导出喷漆", e);
        }
    }

    /**
     * 生成喷漆 VPK 安装到 addons。
     */
    @Tool(name = "installSprayToAddons",
            description = "把本地图片制作成喷漆并打包为 VPK 放入当前已配置的 addons 目录：VPK 内含 materials/vgui/logos/custom/<name>.vtf 与 .vmt，"
                    + "packageName 不传时沿用纹理名。生成的 VPK 不会自动修改 addonlist.txt（是否启用由游戏加载列表决定），"
                    + "纹理名与包名仅保留字母数字下划线连字符。写操作：仅在用户明确要求安装/制作喷漆 Mod 时调用；"
                    + "源图片需为 PNG / JPG / BMP / GIF 且 ≤25MB，size 只支持 64 / 128 / 256 / 512 / 1024（常用 256）。")
    public McpSprayInstallResult installSprayToAddons(
            @ToolParam(description = "源图片绝对路径（PNG / JPG / BMP / GIF，≤25MB）")
            String sourcePath,
            @ToolParam(description = "输出边长像素：64 / 128 / 256 / 512 / 1024（常用 256）")
            Integer size,
            @ToolParam(description = "纹理名（仅保留字母数字 _ -，最长 64 字符；决定 VMT 引用的贴图名）")
            String name,
            @ToolParam(required = false, description = "VPK 包名（不含 .vpk）；不传或空白时沿用纹理名")
            String packageName) {
        requireNotBlank(sourcePath, "sourcePath");
        requireNotBlank(name, "name");
        if (size == null) {
            throw new IllegalArgumentException("size 不能为空：只支持 64 / 128 / 256 / 512 / 1024");
        }
        String safePackage = packageName == null || packageName.isBlank() ? null : packageName.trim();
        String addonDir = AddonDirMcpSupport.requireAddonsDir(configStore).toString();
        try {
            SprayInstallResult result = sprayService.install(sourcePath.trim(), size, name.trim(), safePackage, addonDir);
            log.info("[Tool] installSprayToAddons size={}, packageName={}, outputPath={}", size,
                    result == null ? null : result.getPackageName(),
                    result == null ? null : result.getOutputPath());
            return SprayMcpConverter.toInstallResult(result);
        } catch (IOException e) {
            throw wrap("安装喷漆到 addons", e);
        }
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }

    private static IllegalStateException wrap(String action, IOException e) {
        String message = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
        return new IllegalStateException(action + "失败：" + message, e);
    }
}