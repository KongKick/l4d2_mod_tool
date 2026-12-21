package net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IModVpkContentService 中只读浏览/预览/导出相关方法包装成 AI 可调用的 @Tool 方法：
 *      查看 VPK 目录、读取文本、预览 vtf/pcf/bsp/nav/model/modelTexture/phy、导出 nut/obj。
 * 说明：file() 与 modelMesh() 返回原始二进制字节，模型无法消费，故意不暴露；
 *      预览结果复用冲突工具已有的精简 DTO（不含 PNG / 网格等二进制数据）。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 modVpkContentMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.converter.ConflictMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpBspPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpModelPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpNavPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpPcfPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpPhyPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpVtfPreview;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.converter.VpkContentMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkContent;
import net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj.McpVpkTextFile;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.service.IModVpkContentService;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Mod VPK 内容浏览、预览与导出本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "VPK 内容浏览", summary = "浏览 VPK 内容并预览贴图、模型、地图与脚本")
@Service
@RequiredArgsConstructor
public class ModVpkContentMcpService {

    /** 读取文本时传给领域层的字节上限（最终返回给模型还会再按 8000 字符截断） */
    private static final int TEXT_MAX_BYTES = 64 * 1024;

    private final IModVpkContentService modVpkContentService;
    private final IConfigStore configStore;

    /**
     * 浏览 VPK 内部文件列表。
     */
    @Tool(name = "getVpkContent",
            description = "浏览指定 Mod 的 VPK 内部文件目录：返回 VPK 版本、条目总数、总字节数、是否可编辑（仅 v1 单卷可编辑）及条目列表"
                    + "（path、大小、是否位于外部卷）。条目最多返回 150 条，可用 pathKeyword 按路径关键字过滤"
                    + "（不区分大小写，例如 \"scripts/\"、\".txt\"、\"models/\"）来定位要读或预览的文件。只读。"
                    + "fileName 取自 listMods 返回的 fileName。")
    public McpVpkContent getVpkContent(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk，仅文件名不带路径），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(required = false, description = "可选的路径关键字过滤（子串匹配、不区分大小写），例如 scripts/ 或 .vmt；不传返回全部（前 150 条）")
            String pathKeyword) {
        requireNotBlank(fileName, "fileName");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            VpkContent content = modVpkContentService.content(addonDir.toString(), fileName.trim());
            McpVpkContent view = VpkContentMcpConverter.toContent(content, pathKeyword);
            log.info("[Tool] getVpkContent fileName={}, keyword={}, matched={}, returned={}",
                    fileName, pathKeyword, view.getMatchedCount(), view.getEntriesReturned());
            return view;
        } catch (IOException e) {
            throw wrap("读取 VPK 内容目录", e);
        }
    }

    /**
     * 读取 VPK 内文本条目。
     */
    @Tool(name = "readVpkText",
            description = "读取指定 Mod（VPK）中某个文本文件的内容（如 addoninfo.txt、.vmt、.txt、.cfg、.nut 等），返回解码后的文本、编码、"
                    + "换行方式、字节数与是否截断；原文超过 8000 字符时只返回前 8000 字符并标记 contentTruncated（此时不要整段覆盖写回）。"
                    + "加密的 .nuc 脚本会自动解密读取。只读；entryPath 取自 getVpkContent 返回的 entries[].path。")
    public McpVpkTextFile readVpkText(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部文件路径，取自 getVpkContent 返回的 entries[].path，大小写不敏感")
            String entryPath) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            VpkTextFile file = modVpkContentService.text(addonDir.toString(), fileName.trim(), entryPath.trim(), TEXT_MAX_BYTES);
            log.info("[Tool] readVpkText fileName={}, entryPath={}, encoding={}",
                    fileName, entryPath, file == null ? null : file.getEncoding());
            return VpkContentMcpConverter.toTextFile(file);
        } catch (IOException e) {
            throw wrap("读取 VPK 文本", e);
        }
    }

    /**
     * 解析 .vtf 贴图并返回元信息摘要。
     */
    @Tool(name = "previewVpkVtf",
            description = "解析指定 Mod（VPK）中的 .vtf 贴图文件并返回元信息摘要：宽高、像素格式、mipmap 层数、帧数、是否可解码及失败原因"
                    + "（不返回图片字节）。entryPath 取自 getVpkContent 的 entries[].path。")
    public McpVtfPreview previewVpkVtf(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部 .vtf 文件路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toVtfPreview(
                    modVpkContentService.vtf(addonDir.toString(), fileName.trim(), entryPath.trim()));
        } catch (IOException e) {
            throw wrap("解析 VTF 贴图", e);
        }
    }

    /**
     * 解析 .pcf 粒子文件并返回结构摘要。
     */
    @Tool(name = "previewVpkPcf",
            description = "解析指定 Mod（VPK）中的 .pcf 粒子文件并返回结构摘要：编码版本、元素数、粒子系统数量与系统名称列表、是否可解码及原因。")
    public McpPcfPreview previewVpkPcf(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部 .pcf 文件路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toPcfPreview(
                    modVpkContentService.pcf(addonDir.toString(), fileName.trim(), entryPath.trim()));
        } catch (IOException e) {
            throw wrap("解析 PCF 粒子文件", e);
        }
    }

    /**
     * 解析 .bsp 地图文件并返回结构摘要。
     */
    @Tool(name = "previewVpkBsp",
            description = "解析指定 Mod（VPK）中的 .bsp 地图文件并返回结构摘要：格式版本、实体/贴图/平面/顶点/面/模型/画刷等统计数量与地图属性"
                    + "（不返回实体与贴图明细列表）。")
    public McpBspPreview previewVpkBsp(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部 .bsp 文件路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toBspPreview(
                    modVpkContentService.bsp(addonDir.toString(), fileName.trim(), entryPath.trim()));
        } catch (IOException e) {
            throw wrap("解析 BSP 地图", e);
        }
    }

    /**
     * 解析 .nav 导航网格并返回摘要。
     */
    @Tool(name = "previewVpkNav",
            description = "解析指定 Mod（VPK）中的 .nav 导航网格文件并返回摘要：格式版本、导航区域数、梯子数、掩体点数、连接数、孤立区域数、"
                    + "places 列表、是否完成连通性分析等。")
    public McpNavPreview previewVpkNav(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部 .nav 文件路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toNavPreview(
                    modVpkContentService.nav(addonDir.toString(), fileName.trim(), entryPath.trim()));
        } catch (IOException e) {
            throw wrap("解析 NAV 导航网格", e);
        }
    }

    /**
     * 解析模型（.mdl/.vvd/.vtx）并返回元信息摘要。
     */
    @Tool(name = "previewVpkModel",
            description = "解析指定 Mod（VPK）中的 Source 模型（.mdl/.vvd/.vtx）并返回 LOD0 元信息摘要：模型名称、格式版本、顶点数、三角面数、"
                    + "骨骼数、序列数量与名称、材质名称列表、解析警告、是否可解码及原因。")
    public McpModelPreview previewVpkModel(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部模型文件（.mdl/.vvd/.vtx）路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toModelPreview(
                    modVpkContentService.model(addonDir.toString(), fileName.trim(), entryPath.trim()));
        } catch (IOException e) {
            throw wrap("解析模型", e);
        }
    }

    /**
     * 读取模型材质引用的基础贴图并返回摘要。
     */
    @Tool(name = "previewVpkModelTexture",
            description = "读取指定 Mod（VPK）中某个模型材质引用的基础贴图并返回摘要：宽高、像素格式、mipmap 层数、帧数、是否可解码及原因"
                    + "（不返回图片字节）。entryPath 为模型文件路径或模型返回的贴图路径。")
    public McpVtfPreview previewVpkModelTexture(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部模型文件（.mdl/.vvd/.vtx）或贴图 .vtf 路径，取自 getVpkContent 或 previewVpkModel")
            String entryPath) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toVtfPreview(
                    modVpkContentService.modelTexture(addonDir.toString(), fileName.trim(), entryPath.trim()));
        } catch (IOException e) {
            throw wrap("读取模型贴图", e);
        }
    }

    /**
     * 解析 .phy 物理碰撞信息并返回摘要。
     */
    @Tool(name = "previewVpkPhy",
            description = "解析指定 Mod（VPK）中的 .phy 物理碰撞文件并返回摘要：文件大小、碰撞体数量、总质量、根名称、校验和、是否可解码及原因。")
    public McpPhyPreview previewVpkPhy(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部 .phy 文件路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            return ConflictMcpConverter.toPhyPreview(
                    modVpkContentService.phy(addonDir.toString(), fileName.trim(), entryPath.trim()));
        } catch (IOException e) {
            throw wrap("解析 PHY 物理文件", e);
        }
    }

    /**
     * 把 .nuc 解密导出为 .nut 文件。
     */
    @Tool(name = "exportVpkNut",
            description = "把指定 Mod（VPK）中某个 .nuc 加密脚本解密后导出为 .nut 文件到本机目标路径（只读 VPK，不修改原归档）；"
                    + "目标路径必须是 .nut 结尾且所在目录已存在，若同名文件存在会被覆盖。仅在用户要求导出脚本源码时调用，目标路径由用户指定。")
    public String exportVpkNut(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部 .nuc 文件路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath,
            @ToolParam(description = "导出目标 .nut 文件的绝对路径（父目录必须已存在），由用户指定，例如 D:\\l4d2\\map.nut")
            String targetPath,
            @ToolParam(required = false, description = "可选：编辑会话 ID（beginVpkEdit 返回）；传入时优先导出会话中修改后的版本，不传导出 VPK 当前版本")
            String sessionId) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        requireNotBlank(targetPath, "targetPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            String result = modVpkContentService.exportNut(addonDir.toString(), fileName.trim(),
                    blankToNull(sessionId), entryPath.trim(), targetPath.trim());
            log.info("[Tool] exportVpkNut fileName={}, entryPath={}, targetPath={}", fileName, entryPath, targetPath);
            return result;
        } catch (IOException e) {
            throw wrap("导出 NUT 脚本", e);
        }
    }

    /**
     * 把模型 LOD0 网格导出为 OBJ 文件。
     */
    @Tool(name = "exportVpkObj",
            description = "把指定 Mod（VPK）中某个模型的 LOD0 网格导出为 OBJ 文件到本机目标路径（只读 VPK，不修改原归档）；"
                    + "目标路径必须是 .obj 结尾且所在目录已存在，若同名文件存在会被覆盖。仅在用户要求导出模型网格时调用，目标路径由用户指定。")
    public String exportVpkObj(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "VPK 内部模型文件（.mdl/.vvd/.vtx）路径，取自 getVpkContent 返回的 entries[].path")
            String entryPath,
            @ToolParam(description = "导出目标 .obj 文件的绝对路径（父目录必须已存在），由用户指定，例如 D:\\l4d2\\model.obj")
            String targetPath,
            @ToolParam(required = false, description = "可选：编辑会话 ID（beginVpkEdit 返回）；传入时优先导出会话中修改后的版本，不传导出 VPK 当前版本")
            String sessionId) {
        requireNotBlank(fileName, "fileName");
        requireNotBlank(entryPath, "entryPath");
        requireNotBlank(targetPath, "targetPath");
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            String result = modVpkContentService.exportObj(addonDir.toString(), fileName.trim(),
                    blankToNull(sessionId), entryPath.trim(), targetPath.trim());
            log.info("[Tool] exportVpkObj fileName={}, entryPath={}, targetPath={}", fileName, entryPath, targetPath);
            return result;
        } catch (IOException e) {
            throw wrap("导出 OBJ 模型", e);
        }
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static IllegalStateException wrap(String action, IOException e) {
        String message = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
        return new IllegalStateException(action + "失败：" + message, e);
    }
}