package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMetaMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：只读暴露 IWorkshopMetaService 的 .meta 读取与开关/更新判断能力，用于排查工坊 Mod 元信息。
 * 不暴露：saveFromDownloadAsync()/saveFromDetail()/updateTimeUpdated() 是下载、详情补全与更新检测流程内部的写盘副作用，
 *        直接暴露会绕过流程校验、异步写盘并与更新检测竞争写锁、破坏 .meta 一致性；开关配置已由 ConfigMcpService 覆盖。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 workshopMetaMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMetaMcpService.converter.WorkshopMetaMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMetaMcpService.valobj.McpWorkshopMeta;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;
import net.kick.bis.domain.workshop.service.IWorkshopMetaService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 工坊 .meta 诊断本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "工坊元数据", summary = "读取并诊断工坊 .meta 元数据")
@Service
@RequiredArgsConstructor
public class WorkshopMetaMcpService {

    private final IWorkshopMetaService workshopMetaService;

    /**
     * 读取某个 VPK 对应的工坊 .meta 与开关状态。
     */
    @Tool(name = "readWorkshopMeta",
            description = "只读诊断某个本地 VPK 对应的工坊 .meta 伴随文件（与 VPK 同名同目录的 <文件名>.meta）：返回 metaPresent（是否存在且可解析）、"
                    + "metaEnabled（工坊信息存储开关）、updateCheckEnabled（更新检测开关）、updateAvailable（.meta 中远端 time_updated 是否晚于本地 downloaded_at；"
                    + "即使自动检测开关关闭也会按时间比较给出结果），以及 .meta 内的 workshopId、title、author、description（截断到 1000 字符）、previewUrl、"
                    + "fileUrl、downloadedAt、timeUpdated。metaPresent=false 表示 .meta 不存在、JSON 损坏或工坊 ID 为空。"
                    + "只读磁盘，不发起网络请求、不写文件。vpkPath 需为绝对路径，可由 getConfig 的 addonsDir 与 listMods 返回的 fileName 拼出；"
                    + "仅在用户询问某个工坊 Mod 的本地元信息或为什么检测不到更新时调用。")
    public McpWorkshopMeta readWorkshopMeta(
            @ToolParam(description = "本地 VPK 文件的绝对路径（例如 addonsDir 目录 + listMods 返回的 fileName）")
            String vpkPath) {
        if (vpkPath == null || vpkPath.isBlank()) {
            throw new IllegalArgumentException("vpkPath 不能为空：请传入本地 VPK 文件的绝对路径");
        }
        Path path;
        try {
            path = Paths.get(vpkPath.trim());
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("vpkPath 不是合法的文件路径：" + e.getMessage(), e);
        }
        if (!path.isAbsolute()) {
            throw new IllegalArgumentException("vpkPath 必须是绝对路径，例如 addonsDir 目录 + listMods 返回的 fileName");
        }
        WorkshopMeta meta = workshopMetaService.read(path);
        boolean metaEnabled = workshopMetaService.isMetaEnabled();
        boolean updateCheckEnabled = workshopMetaService.isUpdateCheckEnabled();
        boolean updateAvailable = meta != null && workshopMetaService.isUpdateAvailable(meta);
        McpWorkshopMeta view = WorkshopMetaMcpConverter.toView(path, meta, metaEnabled, updateCheckEnabled, updateAvailable);
        log.info("[Tool] readWorkshopMeta vpkPath={}, metaPresent={}, metaEnabled={}, updateCheckEnabled={}, updateAvailable={}",
                path, view.isMetaPresent(), view.isMetaEnabled(), view.isUpdateCheckEnabled(), view.isUpdateAvailable());
        return view;
    }
}