package net.kick.bis.domain.agent.service.armory.mcp.server.dataDirMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.dataDirMcpService.converter.DataDirMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.dataDirMcpService.valobj.McpDataDirStatus;
import net.kick.bis.domain.dataDir.service.IDataDirService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;

/*
 * 文件职责：数据目录管理类 AI 工具（@Tool 方法，走 local 通道进程内调用），对应 IDataDirService 的三个能力：
 *          getDataDirStatus（查询状态）、requestDataDirChange（登记切换请求）、cancelDataDirChange（取消请求）。
 * 说明：切换请求不会立即生效——只写一个待生效请求文件，下次启动时才迁移数据，因此可通过取消请求回退；
 *      受检异常 IOException 必须在这里转成运行时异常，否则 Spring AI 默认异常处理器会直接中断整轮对话。
 */
@Slf4j
@McpServiceMeta(name = "数据目录", summary = "查询数据目录状态、空间占用及目录切换")
@Service
@RequiredArgsConstructor
public class DataDirMcpService {

    private final IDataDirService dataDirService;

    /**
     * 查询当前数据目录状态。
     *
     * @return 数据目录精简状态（路径、模式、占用大小、待生效请求、警告）
     * 副作用：只读目录并统计占用体积
     */
    @Tool(name = "getDataDirStatus",
            description = "查询软件当前的数据目录状态：当前数据根目录、模式（默认/便携/自定义/旧版）、数据库/快照/回收站/日志的位置与占用大小，"
                    + "以及是否已登记待生效的目录切换和迁移警告。"
                    + "用户问『软件数据存在哪』『快照/回收站占多少空间』『切换数据目录怎么还没生效』时调用。")
    public McpDataDirStatus getDataDirStatus() {
        McpDataDirStatus status = DataDirMcpConverter.toMcpDataDirStatus(dataDirService.status());
        log.info("[Tool] getDataDirStatus dataDir={}", status == null ? null : status.getDataDir());
        return status;
    }

    /**
     * 登记数据目录切换请求（下次启动生效）。
     *
     * @param targetDir 目标目录绝对路径；空字符串表示恢复系统默认目录
     * @return 给模型转述的结果说明
     * 异常：便携模式、目标与当前相同、目标不是目录或不可写时抛 IllegalArgumentException（message 为可读中文）
     * 副作用：在数据目录写入待生效的切换请求文件，不移动数据
     */
    @Tool(name = "requestDataDirChange",
            description = "登记数据目录切换请求：下次启动软件时才会把现有数据迁移到目标目录并切换，不会立即生效。"
                    + "targetDir 传空字符串表示恢复系统默认目录。"
                    + "只有用户明确提出要更换数据目录时才调用；便携模式下不可修改，目标不能与当前目录相同。")
    public String requestDataDirChange(
            @ToolParam(description = "目标数据目录的绝对路径；传空字符串表示恢复系统默认目录") String targetDir) {
        try {
            dataDirService.requestChange(targetDir);
        } catch (IOException e) {
            log.warn("[Tool] requestDataDirChange 失败 targetDir={}", targetDir, e);
            throw new IllegalStateException("登记数据目录切换请求失败：" + message(e), e);
        }
        String target = targetDir == null || targetDir.isBlank() ? "系统默认目录" : targetDir;
        log.info("[Tool] requestDataDirChange 已登记目标 {}", target);
        return "已登记数据目录切换请求，目标：" + target + "。该请求不会立即生效，需要重启软件后才会迁移数据；"
                + "如需取消请调用 cancelDataDirChange。";
    }

    /**
     * 取消已登记但尚未生效的数据目录切换请求。
     *
     * @return 给模型转述的结果说明
     * 副作用：删除待生效的切换请求文件
     */
    @Tool(name = "cancelDataDirChange",
            description = "取消已登记但尚未生效的数据目录切换请求。用户说『不换目录了』『取消切换数据目录』时调用。")
    public String cancelDataDirChange() {
        boolean cancelled;
        try {
            cancelled = dataDirService.cancelPendingChange();
        } catch (IOException e) {
            log.warn("[Tool] cancelDataDirChange 失败", e);
            throw new IllegalStateException("取消数据目录切换请求失败：" + message(e), e);
        }
        log.info("[Tool] cancelDataDirChange cancelled={}", cancelled);
        return cancelled
                ? "已取消待生效的数据目录切换请求。"
                : "当前没有待生效的数据目录切换请求，无需取消。";
    }

    private static String message(Exception e) {
        return e.getMessage() == null || e.getMessage().isBlank()
                ? e.getClass().getSimpleName() : e.getMessage();
    }
}