package net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IVpkService（单文件 VPK 解包/打包工具箱）包装成 AI 可调用的 @Tool 方法。
 * 说明：IVpkContentService 的浏览/预览/编辑能力已由 modVpkContentMcpService 与 modVpkEditMcpService 通过 IModVpkContentService 完整覆盖
 *      （以 Mod 文件名为入口，自动定位 addons 下真实路径），不重复创建同功能工具；
 *      file()/modelMesh() 等返回原始字节的方法仍不暴露。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 vpkMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService.converter.VpkMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService.valobj.McpVpkPackResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.vpkMcpService.valobj.McpVpkUnpackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkUnpackResult;
import net.kick.bis.domain.vpk.service.IVpkService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;

/**
 * VPK 打包/解包本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "VPK 打包解包", summary = "解包 VPK 或重新打包 VPK 文件")
@Service
@RequiredArgsConstructor
public class VpkMcpService {

    private final IVpkService vpkService;

    /**
     * 解包单个 VPK 文件。
     */
    @Tool(name = "unpackVpk",
            description = "把本机一个 .vpk 文件解包到指定根目录下自动新建的同名文件夹（重名时追加 (1)、(2)…，不覆盖已有目录）："
                    + "写出全部内嵌条目，外部归档条目（xxx_001.vpk）无法从单文件解出会跳过并计入 skippedFiles；内部绝对路径与 .. 路径穿越会被拦截。"
                    + "写操作（在 targetRoot 下创建目录并写文件）：仅在用户明确要求解包某个 VPK 且给出 vpkPath 与已存在的 targetRoot 绝对路径时调用；"
                    + "若目标是已安装的 Mod，vpkPath 可由配置的 addons 目录 + 文件名拼出。")
    public McpVpkUnpackResult unpackVpk(
            @ToolParam(description = "源 .vpk 文件绝对路径（例如 D:\\l4d2\\addons\\xxx.vpk）")
            String vpkPath,
            @ToolParam(description = "已存在的解包目标根目录绝对路径（解压文件夹会创建在它下面）")
            String targetRoot) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(targetRoot, "targetRoot");
        try {
            VpkUnpackResult result = vpkService.unpack(vpkPath.trim(), targetRoot.trim());
            log.info("[Tool] unpackVpk vpkPath={}, outputDir={}, extracted={}, skipped={}", vpkPath,
                    result == null ? null : result.getOutputDir(),
                    result == null ? null : result.getExtractedFiles(),
                    result == null ? null : result.getSkippedFiles());
            return VpkMcpConverter.toUnpackResult(result);
        } catch (IOException e) {
            throw wrap("解包 VPK", e);
        }
    }

    /**
     * 把目录打包成 VPK。
     */
    @Tool(name = "packVpk",
            description = "把一个已存在的源目录递归打包成 VPK v1 单文件，输出到已存在的 outputDir：outputName 不含 .vpk 扩展名，不传或空白时用源目录名，"
                    + "非法字符会替换为下划线；同名文件不覆盖而自动追加 (1) 序号；目录为空/文件超出 v1 的 4GB 偏移限制会报错，"
                    + "中途失败会删除半成品文件。写操作（在 outputDir 生成 .vpk）：仅在用户明确要求把某个目录打包成 VPK 且给出 sourceDir 与 outputDir 绝对路径时调用。")
    public McpVpkPackResult packVpk(
            @ToolParam(description = "已存在的源目录绝对路径（递归收集其中全部文件）")
            String sourceDir,
            @ToolParam(description = "已存在的输出目录绝对路径（生成的 .vpk 会写入这里）")
            String outputDir,
            @ToolParam(required = false, description = "输出文件名（不含 .vpk 扩展名）；不传或空白时使用源目录名")
            String outputName) {
        requireNotBlank(sourceDir, "sourceDir");
        requireNotBlank(outputDir, "outputDir");
        String safeName = outputName == null || outputName.isBlank() ? null : outputName.trim();
        try {
            VpkPackResult result = vpkService.pack(sourceDir.trim(), outputDir.trim(), safeName);
            log.info("[Tool] packVpk sourceDir={}, outputDir={}, outputPath={}, packed={}", sourceDir,
                    outputDir, result == null ? null : result.getOutputPath(),
                    result == null ? null : result.getPackedFiles());
            return VpkMcpConverter.toPackResult(result);
        } catch (IOException e) {
            throw wrap("打包 VPK", e);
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