package net.kick.bis.domain.agent.service.armory.mcp.server.tagIndexMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 ITagIndexStore（Mod 自定义标签与隐藏状态索引）的安全子集包装成 AI 可调用的 @Tool 方法。
 * 不暴露：rename()/delete() 是改名/删除 Mod 流程中的索引迁移/清理钩子，由 renameMod、移动 Mod、回收站等上层操作自动调用；
 *        单独暴露容易造成标签错位或孤儿记录，因此不提供给模型。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 tagIndexMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.tagIndexMcpService.converter.TagIndexMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.tagIndexMcpService.valobj.McpModTag;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.domain.tagIndexStore.service.ITagIndexStore;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Mod 标签与隐藏状态本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "标签管理", summary = "读取与保存 Mod 标签，设置隐藏状态")
@Service
@RequiredArgsConstructor
public class TagIndexMcpService {

    private final ITagIndexStore tagIndexStore;

    /**
     * 查询 Mod 标签与隐藏状态。
     */
    @Tool(name = "getModTag",
            description = "查询某个 Mod 文件在本地标签索引中的主标签、副标签与隐藏状态（文件名大小写不敏感）；未自定义时 indexed=false，"
                    + "界面展示会回退到 VPK 自动识别标签。只读；用户问「这个 Mod 的标签是什么/有没有被隐藏」或修改标签前调用。")
    public McpModTag getModTag(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk，仅文件名不带路径），取自 listMods 返回的 fileName")
            String fileName) {
        requireNotBlank(fileName, "fileName");
        String name = fileName.trim();
        TagEntry entry = tagIndexStore.get(name);
        log.info("[Tool] getModTag fileName={}, indexed={}", name, entry != null);
        return TagIndexMcpConverter.toView(name, entry);
    }

    /**
     * 写入/清除 Mod 自定义标签。
     */
    @Tool(name = "saveModTag",
            description = "写入或清除某个 Mod 的自定义标签：primaryTag 为主标签，secondaryTags 为副标签列表（null 与空白项会被过滤）；"
                    + "主标签与副标签都为空/不传时等价于清除自定义标签并恢复 VPK 自动识别（如果该 Mod 处于隐藏状态，隐藏标记会保留）；"
                    + "只影响软件展示，不移动/改名文件、不影响游戏加载。写操作：仅在用户明确要求给某个 Mod 打标签/改标签/清除标签时调用。")
    public McpModTag saveModTag(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk，仅文件名不带路径），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(required = false, description = "主标签；不传或空白表示清空主标签")
            String primaryTag,
            @ToolParam(required = false, description = "副标签列表；不传或空列表表示清空副标签")
            List<String> secondaryTags) {
        requireNotBlank(fileName, "fileName");
        String name = fileName.trim();
        String primary = primaryTag == null ? "" : primaryTag.trim();
        tagIndexStore.save(name, primary, secondaryTags);
        TagEntry updated = tagIndexStore.get(name);
        log.info("[Tool] saveModTag fileName={}, primary={}, secondaryCount={}", name, primary,
                secondaryTags == null ? 0 : secondaryTags.size());
        return TagIndexMcpConverter.toView(name, updated);
    }

    /**
     * 设置隐藏状态。
     */
    @Tool(name = "setModHidden",
            description = "设置或取消某个 Mod 的隐藏状态：hidden=true 在软件列表中隐藏该 Mod，false 取消隐藏。只写本地标签索引，不改名、"
                    + "不移动文件、不禁用 Mod，也不影响游戏加载；无标签时取消隐藏会同时清除该 Mod 的索引行。"
                    + "写操作：仅在用户明确要求隐藏/取消隐藏某个 Mod 时调用。")
    public McpModTag setModHidden(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk，仅文件名不带路径），取自 listMods 返回的 fileName")
            String fileName,
            @ToolParam(description = "true 隐藏 / false 取消隐藏")
            Boolean hidden) {
        requireNotBlank(fileName, "fileName");
        if (hidden == null) {
            throw new IllegalArgumentException("hidden 不能为空：true 隐藏 / false 取消隐藏");
        }
        String name = fileName.trim();
        tagIndexStore.setHidden(name, hidden);
        TagEntry updated = tagIndexStore.get(name);
        log.info("[Tool] setModHidden fileName={}, hidden={}", name, hidden);
        return TagIndexMcpConverter.toView(name, updated);
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}