package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IConflictFileService（冲突文件多格式预览、替换与导出）包装成 AI 可调用的 @Tool 方法。
 * 说明：file() 和 modelMesh() 返回原始二进制字节，模型无法消费，故意不暴露为工具；
 *      其余方法均转为精简摘要返回（不包含 PNG / 网格等二进制数据）。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 conflictFileMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.converter.ConflictMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpBspPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpModelPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpNavPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpPcfPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpPhyPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpVpkCommitResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpVtfPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.conflict.model.valobj.ConflictFileInfo;
import net.kick.bis.domain.conflict.service.IConflictFileService;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 冲突文件预览、替换与导出本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "冲突文件处理", summary = "预览、替换和导出冲突文件中的贴图、模型、地图与脚本")
@Service
@RequiredArgsConstructor
public class ConflictFileMcpService {

    private final IConflictFileService conflictFileService;
    private final IConfigStore configStore;

    /**
     * 读取条目基础信息。
     */
    @Tool(name = "getConflictFileInfo",
            description = "读取某个冲突文件条目在指定 Mod（VPK）中的基础信息：实际大小写路径、字节数、所在 VPK、"
                    + "是否位于外部卷（外部卷条目不支持预览/替换）。用户想确认某个冲突文件在某个 Mod 里多大、是否存在时调用；"
                    + "vpkPath 和 filePath 取自 checkConflicts 返回结果。")
    public ConflictFileInfo getConflictFileInfo(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部相对路径，取自 checkConflicts 返回的 files，大小写不敏感")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ConflictFileInfo info = conflictFileService.info(addonDir, vpkPath, filePath);
            log.info("[Tool] getConflictFileInfo vpkPath={}, filePath={}, sizeBytes={}",
                    vpkPath, filePath, info == null ? null : info.getSizeBytes());
            return info;
        } catch (IOException e) {
            throw new IllegalStateException("读取冲突文件信息失败：" + e.getMessage(), e);
        }
    }

    /**
     * 解析 .vtf 贴图并返回元信息摘要。
     */
    @Tool(name = "previewConflictVtf",
            description = "解析某个冲突文件中的 .vtf 贴图并返回元信息摘要：宽高、像素格式、mipmap 层数、帧数、是否可解码及失败原因"
                    + "（不返回图片字节）。用户想了解贴图规格或为什么无法预览时调用。")
    public McpVtfPreview previewConflictVtf(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部 .vtf 文件的相对路径，取自 checkConflicts 返回的 files")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toVtfPreview(conflictFileService.vtf(addonDir, vpkPath, filePath));
        } catch (IOException e) {
            throw new IllegalStateException("解析 VTF 贴图失败：" + e.getMessage(), e);
        }
    }

    /**
     * 解析 .pcf 粒子文件并返回结构摘要。
     */
    @Tool(name = "previewConflictPcf",
            description = "解析某个冲突文件中的 .pcf 粒子文件并返回结构摘要：编码版本、元素数、粒子系统数量与系统名称列表、是否可解码及原因。"
                    + "用户想了解粒子特效文件内容时调用。")
    public McpPcfPreview previewConflictPcf(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部 .pcf 文件的相对路径，取自 checkConflicts 返回的 files")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toPcfPreview(conflictFileService.pcf(addonDir, vpkPath, filePath));
        } catch (IOException e) {
            throw new IllegalStateException("解析 PCF 粒子文件失败：" + e.getMessage(), e);
        }
    }

    /**
     * 解析 .bsp 地图文件并返回结构摘要。
     */
    @Tool(name = "previewConflictBsp",
            description = "解析某个冲突文件中的 .bsp 地图文件并返回结构摘要：格式版本、实体/贴图/平面/顶点/面/模型/画刷等统计数量与地图属性"
                    + "（不返回实体与贴图明细列表）。用户想了解冲突地图文件的结构或规模时调用。")
    public McpBspPreview previewConflictBsp(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部 .bsp 文件的相对路径，取自 checkConflicts 返回的 files")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toBspPreview(conflictFileService.bsp(addonDir, vpkPath, filePath));
        } catch (IOException e) {
            throw new IllegalStateException("解析 BSP 地图失败：" + e.getMessage(), e);
        }
    }

    /**
     * 解析 .nav 导航网格并返回摘要。
     */
    @Tool(name = "previewConflictNav",
            description = "解析某个冲突文件中的 .nav 导航网格文件并返回摘要：格式版本、导航区域数、梯子数、掩体点数、连接数、孤立区域数、"
                    + "places 列表、是否完成连通性分析等。用户想了解导航网格情况时调用。")
    public McpNavPreview previewConflictNav(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部 .nav 文件的相对路径，取自 checkConflicts 返回的 files")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toNavPreview(conflictFileService.nav(addonDir, vpkPath, filePath));
        } catch (IOException e) {
            throw new IllegalStateException("解析 NAV 导航网格失败：" + e.getMessage(), e);
        }
    }

    /**
     * 解析模型（.mdl/.vvd/.vtx）并返回元信息摘要。
     */
    @Tool(name = "previewConflictModel",
            description = "解析某个冲突文件中的 Source 模型（.mdl/.vvd/.vtx）并返回 LOD0 元信息摘要：模型名称、格式版本、顶点数、三角面数、"
                    + "骨骼数、序列数量与名称、材质名称列表、解析警告、是否可解码及原因。用户想了解冲突模型文件时调用。")
    public McpModelPreview previewConflictModel(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部模型文件（.mdl/.vvd/.vtx）的相对路径，取自 checkConflicts 返回的 files")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toModelPreview(conflictFileService.model(addonDir, vpkPath, filePath));
        } catch (IOException e) {
            throw new IllegalStateException("解析模型失败：" + e.getMessage(), e);
        }
    }

    /**
     * 读取模型材质引用的基础贴图并返回摘要。
     */
    @Tool(name = "previewConflictModelTexture",
            description = "读取某个冲突模型材质引用的基础贴图（跨 VPK 查找并解码）并返回摘要：宽高、像素格式、mipmap 层数、帧数、是否可解码及原因"
                    + "（不返回图片字节）。用户想看模型用的贴图规格时调用。")
    public McpVtfPreview previewConflictModelTexture(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部模型文件的相对路径，取自 checkConflicts 返回的 files 或 previewConflictModel 返回的 path")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toVtfPreview(conflictFileService.modelTexture(addonDir, vpkPath, filePath));
        } catch (IOException e) {
            throw new IllegalStateException("读取模型贴图失败：" + e.getMessage(), e);
        }
    }

    /**
     * 解析 .phy 物理碰撞信息并返回摘要。
     */
    @Tool(name = "previewConflictPhy",
            description = "解析某个冲突文件中的 .phy 物理碰撞文件并返回摘要：文件大小、碰撞体数量、总质量、根名称、校验和、是否可解码及原因。"
                    + "用户想了解物理碰撞文件情况时调用。")
    public McpPhyPreview previewConflictPhy(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部 .phy 文件的相对路径，取自 checkConflicts 返回的 files")
            String filePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toPhyPreview(conflictFileService.phy(addonDir, vpkPath, filePath));
        } catch (IOException e) {
            throw new IllegalStateException("解析 PHY 物理文件失败：" + e.getMessage(), e);
        }
    }

    /**
     * 用本机文件替换 VPK 中已有条目并重建 VPK。
     */
    @Tool(name = "replaceConflictFile",
            description = "用本机磁盘上的一个文件替换指定 Mod（VPK）中已有的冲突条目，并立即重建该 VPK（同目录自动生成 .bak 备份，只影响该 VPK）。"
                    + "写操作：仅在用户明确要求替换冲突文件、且给出了本机上用于替换的文件路径时调用。")
    public McpVpkCommitResult replaceConflictFile(
            @ToolParam(description = "目标 VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部相对路径，取自 checkConflicts 返回的 files")
            String filePath,
            @ToolParam(description = "本机上用于替换的新文件绝对路径（由用户提供，必须真实存在）")
            String sourceFilePath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        requireNotBlank(sourceFilePath, "sourceFilePath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        Path source = Paths.get(sourceFilePath);
        if (!Files.isRegularFile(source)) {
            throw new IllegalArgumentException("用于替换的文件不存在或不是普通文件：" + sourceFilePath);
        }
        try (InputStream input = Files.newInputStream(source)) {
            VpkCommitResult result = conflictFileService.replace(addonDir, vpkPath, filePath, input, Files.size(source));
            log.info("[Tool] replaceConflictFile vpkPath={}, filePath={}, source={}", vpkPath, filePath, source);
            return ConflictMcpConverter.toCommitResult(result);
        } catch (IOException e) {
            throw new IllegalStateException("替换冲突文件失败：" + e.getMessage(), e);
        }
    }

    /**
     * 把 .nuc 解密后导出为 .nut 文件。
     */
    @Tool(name = "exportConflictNut",
            description = "把指定 Mod（VPK）中某个 .nuc 脚本解密后导出为 .nut 文件到本机目标路径（只读 VPK，不修改原归档）。"
                    + "仅在用户要求导出脚本源码时调用，目标路径由用户指定。")
    public String exportConflictNut(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部 .nuc 文件的相对路径，取自 checkConflicts 返回的 files")
            String filePath,
            @ToolParam(description = "导出目标文件的绝对路径（例如 D:\\l4d2\\map.nut），由用户指定")
            String targetPath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        requireNotBlank(targetPath, "targetPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            String result = conflictFileService.exportNut(addonDir, vpkPath, filePath, targetPath);
            log.info("[Tool] exportConflictNut vpkPath={}, filePath={}, targetPath={}", vpkPath, filePath, targetPath);
            return result;
        } catch (IOException e) {
            throw new IllegalStateException("导出 NUT 脚本失败：" + e.getMessage(), e);
        }
    }

    /**
     * 把模型 LOD0 网格导出为 OBJ 文件。
     */
    @Tool(name = "exportConflictObj",
            description = "把指定 Mod（VPK）中某个模型的 LOD0 网格导出为 OBJ 文件到本机目标路径（只读 VPK，不修改原归档）。"
                    + "仅在用户要求导出模型网格时调用，目标路径由用户指定。")
    public String exportConflictObj(
            @ToolParam(description = "VPK 绝对路径，取自 checkConflicts 返回的 vpkFiles[].path")
            String vpkPath,
            @ToolParam(description = "VPK 内部模型文件（.mdl/.vvd/.vtx）的相对路径，取自 checkConflicts 返回的 files")
            String filePath,
            @ToolParam(description = "导出目标 OBJ 文件的绝对路径（例如 D:\\l4d2\\model.obj），由用户指定")
            String targetPath) {
        requireNotBlank(vpkPath, "vpkPath");
        requireNotBlank(filePath, "filePath");
        requireNotBlank(targetPath, "targetPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            String result = conflictFileService.exportObj(addonDir, vpkPath, filePath, targetPath);
            log.info("[Tool] exportConflictObj vpkPath={}, filePath={}, targetPath={}", vpkPath, filePath, targetPath);
            return result;
        } catch (IOException e) {
            throw new IllegalStateException("导出 OBJ 模型失败：" + e.getMessage(), e);
        }
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}