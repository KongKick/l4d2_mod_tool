package net.kick.bis.domain.agent.service.armory.mcp.server.workshopUpdateMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IWorkshopUpdateService 的同步更新检测 check() 包装成 AI 可调用的 @Tool 方法。
 * 不暴露：checkAsync() / checkIfDue() 是调度器/启动时的异步触发钩子（checkIfDue 按 24 小时间隔判断），
 *        由前端触发与后台调度自行调用；单独暴露会产生重复后台任务与不可控时机，不提供给模型。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 workshopUpdateMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopUpdateMcpService.converter.WorkshopUpdateMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopUpdateMcpService.valobj.McpWorkshopUpdateResult;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.workshop.model.valobj.WorkshopUpdateResult;
import net.kick.bis.domain.workshop.service.IWorkshopUpdateService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

/**
 * 工坊 Mod 更新检测本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "工坊更新", summary = "检测已订阅工坊 Mod 的更新")
@Service
@RequiredArgsConstructor
public class WorkshopUpdateMcpService {

    private final IWorkshopUpdateService workshopUpdateService;
    private final IConfigStore configStore;

    /**
     * 同步执行一次本地工坊 Mod 更新检测。
     */
    @Tool(name = "checkWorkshopUpdates",
            description = "同步执行一次本机已安装创意工坊 Mod 的更新检测（只检查并给出可更新列表，不自动下载、不替换 VPK 文件）："
                    + "读取当前 addons 目录中带工坊 .meta 的 Mod，批量查询工坊远端更新时间并与本地下载时间比较，返回 checked（是否真正执行）、checkedCount、updateCount、"
                    + "unavailableCount、failedCount、有更新的 VPK 文件名 files、checkedAt 与中文 message；检测过程会回写各 .meta 的远端更新时间与配置里的上次检查时间。"
                    + "工坊信息存储或更新检测开关未开启、或没有候选 Mod 时返回 checked=false 与 message；未配置游戏目录会报错（可引导用户提供目录后调用 saveGameDir）；"
                    + "同一时间只允许一次检测，已有检测在运行时返回错误提示。依赖用户配置的游戏目录与开关，会把本地匹配结果与工坊远端比对后标记，不做下载。"
                    + "副作用：读取磁盘 .meta、发起工坊镜像 HTTP 请求（耗时取决于 Mod 数量）、回写 .meta 与配置。仅在用户明确要求检测已安装 Mod 更新时调用。")
    public McpWorkshopUpdateResult checkWorkshopUpdates() {
        // 提前校验 addons 目录，未配置时给出带 saveGameDir 引导的提示
        AddonDirMcpSupport.requireAddonsDir(configStore);
        WorkshopUpdateResult result = workshopUpdateService.check();
        McpWorkshopUpdateResult converted = WorkshopUpdateMcpConverter.toResult(result);
        log.info("[Tool] checkWorkshopUpdates checked={}, checkedCount={}, updateCount={}, failedCount={}",
                converted.isChecked(), converted.getCheckedCount(), converted.getUpdateCount(), converted.getFailedCount());
        return converted;
    }
}