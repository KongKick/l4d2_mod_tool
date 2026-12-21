package net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IUpdateService（版本检查、下载源与测速、安装包后台下载/取消/进度）包装成 AI 可调用的 @Tool 方法。
 * 安全：check/测速/下载都会发起外部 HTTPS/UDP 请求或写数据目录 updates，描述限定仅在用户明确要求时调用；
 *      下载只下载不安装，安装由前端/Tauri 侧执行。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 updateMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.converter.UpdateMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj.McpUpdateCheckResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj.McpUpdateMirrors;
import net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj.McpUpdateProgress;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.model.valobj.UpdateMirror;
import net.kick.bis.domain.update.model.valobj.UpdateProgress;
import net.kick.bis.domain.update.service.IUpdateService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 版本更新本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "软件更新", summary = "检查版本更新、镜像源并下载更新包")
@Service
@RequiredArgsConstructor
public class UpdateMcpService {

    private final IUpdateService updateService;

    /**
     * 读取最近一次检查结果缓存。
     */
    @Tool(name = "getUpdateStatus",
            description = "读取最近一次版本检查结果（不发起网络请求）：state=pending（尚未检查或检查进行中）/ ok（已拿到最新 Release："
                    + "latestVersion、releaseUrl、assetName、assetUrl、assetSize、publishedAt、notes）/ error（message 为失败原因）。"
                    + "只读缓存；服务不比较当前软件版本是否比最新版旧，是否更新需结合界面版本判断。用户问「有没有新版本/更新状态」时可先调用。")
    public McpUpdateCheckResult getUpdateStatus() {
        UpdateCheckResult result = updateService.current();
        log.info("[Tool] getUpdateStatus state={}",
                result == null || result.getState() == null ? null : result.getState().getValue());
        return UpdateMcpConverter.toCheckResult(result);
    }

    /**
     * 发起检查更新。
     */
    @Tool(name = "checkForUpdate",
            description = "立即发起版本检查并更新缓存：优先请求 GitCode 最新 Release，失败回退 GitHub 与镜像；不会抛异常，网络不可达/超时会返回 "
                    + "state=error 与中文 message。副作用：发起外部 HTTPS 请求（多层回退最坏可能耗时十几秒），成功后覆盖 getUpdateStatus 的缓存。"
                    + "仅在用户明确要求检查更新/查最新版本时调用。")
    public McpUpdateCheckResult checkForUpdate() {
        UpdateCheckResult result = updateService.check();
        log.info("[Tool] checkForUpdate state={}, latestVersion={}",
                result == null || result.getState() == null ? null : result.getState().getValue(),
                result == null ? null : result.getLatestVersion());
        return UpdateMcpConverter.toCheckResult(result);
    }

    /**
     * 获取下载源（可选测速）。
     */
    @Tool(name = "getUpdateMirrors",
            description = "获取当前检查结果对应的安装包下载源列表（GitCode 在首位、其次 GitHub、最后镜像；direct 表示完整直链还是镜像前缀）；"
                    + "probe=false（默认）只读不发网络请求，latencyMs 恒为 0；probe=true 会对每个下载源并行发 HEAD/GET 探测真实安装包地址并测速（耗时数秒，"
                    + "latencyMs=-1 表示超时/不可用，>=1 为毫秒延迟）。若当前只有「自动选择」一项，说明还没检查到安装包，可先 checkForUpdate。")
    public McpUpdateMirrors getUpdateMirrors(
            @ToolParam(required = false, description = "是否并行测速：true 发起网络探测，false/不传仅列出下载源（不测速）")
            Boolean probe) {
        boolean doProbe = Boolean.TRUE.equals(probe);
        List<UpdateMirror> mirrors = doProbe ? updateService.probeMirrors() : updateService.mirrors();
        log.info("[Tool] getUpdateMirrors probe={}, count={}", doProbe, mirrors == null ? 0 : mirrors.size());
        return UpdateMcpConverter.toMirrors(mirrors, doProbe);
    }

    /**
     * 读取安装包下载进度。
     */
    @Tool(name = "getUpdateDownloadProgress",
            description = "读取当前安装包下载进度（不发起网络请求、只读内存缓存）：stage=idle（未开始/已取消）/ downloading / done（filePath 为下载完成"
                    + "的安装包绝对路径）/ failed，并返回 percent、已下载/总字节数、实时速度、版本号、文件名与错误信息。下载是后台线程，启动下载后可多次调用本工具查看进度。")
    public McpUpdateProgress getUpdateDownloadProgress() {
        UpdateProgress progress = updateService.progress();
        log.info("[Tool] getUpdateDownloadProgress stage={}, percent={}",
                progress == null ? null : progress.getStage(),
                progress == null ? null : progress.getPercent());
        return UpdateMcpConverter.toProgress(progress);
    }

    /**
     * 开始后台下载安装包。
     */
    @Tool(name = "startUpdateDownload",
            description = "开始后台下载最近一次检查到的更新安装包（异步，立即返回初始进度 downloading 或 failed）：安装包写入数据目录 updates 文件夹，"
                    + "不执行安装；已在下载中时直接返回当前进度；没有可用安装包时返回 stage=failed。mirror 传空表示自动选择主源，也可传 getUpdateMirrors "
                    + "返回的某个下载源 url（直链或镜像前缀），不要自行编造地址。写操作（创建/写入下载文件并广播进度）：仅在用户明确要求下载更新安装包时调用，"
                    + "调用后用 getUpdateDownloadProgress 查看进度。")
    public McpUpdateProgress startUpdateDownload(
            @ToolParam(required = false, description = "下载源 url（取自 getUpdateMirrors 返回的 mirrors[].url）或直接传空使用自动主源")
            String mirror) {
        String safeMirror = mirror == null ? "" : mirror.trim();
        UpdateProgress progress = updateService.startDownload(safeMirror);
        log.info("[Tool] startUpdateDownload mirror={}, stage={}",
                safeMirror, progress == null ? null : progress.getStage());
        return UpdateMcpConverter.toProgress(progress);
    }

    /**
     * 取消安装包下载。
     */
    @Tool(name = "cancelUpdateDownload",
            description = "请求取消正在进行的更新安装包下载：仅置取消标记，下载线程在下一个缓冲区周期中止并删除临时文件（进度随后变为 idle/已取消）。"
                    + "仅在用户明确要求取消下载时调用；没有进行中的下载任务时返回提示信息。")
    public String cancelUpdateDownload() {
        boolean cancelled = updateService.cancelDownload();
        log.info("[Tool] cancelUpdateDownload cancelled={}", cancelled);
        return cancelled ? "已请求取消更新安装包下载，稍后可用 getUpdateDownloadProgress 确认进度。" : "当前没有正在进行的更新安装包下载任务。";
    }
}