package net.kick.bis.domain.agent.service.armory.mcp.server.problemScanMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IProblemScanService（问题 Mod 二分查找会话 + 启动游戏）包装成 AI 可调用的 @Tool 方法。
 * 安全：start/submit 会真实移动 addons 下 Mod 文件（把候选前半移入 disabled），会话期间游戏状态被改动；
 *      工具描述强制要求按流程引导用户验证，并在放弃时 restore。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 problemScanMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.problemScanMcpService.converter.ProblemScanMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.problemScanMcpService.valobj.McpProblemScanSession;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;
import net.kick.bis.domain.problemScan.service.IProblemScanService;
import net.kick.bis.types.enums.ProblemScanSubmitResultEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.Locale;

/**
 * 问题 Mod 二分查找本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "问题排查", summary = "通过二分扫描定位导致异常的 Mod")
@Service
@RequiredArgsConstructor
public class ProblemScanMcpService {

    private final IProblemScanService problemScanService;
    private final IConfigStore configStore;

    /**
     * 读取当前查找会话。
     */
    @Tool(name = "getProblemScanSession",
            description = "查询当前「问题 Mod 二分查找」会话状态（none 未开始 / active 进行中 / found 已定位 / restored 已恢复），"
                    + "返回轮次、当前候选 Mod 数量与文件名（最多 60 个）、本轮被临时禁用的 Mod 数量与名单、定位到的可疑 Mod 及提示信息。"
                    + "只读。用户问『二分排查到哪一步了』或继续排查前调用。")
    public McpProblemScanSession getProblemScanSession() {
        ProblemScanSession session = problemScanService.getSession();
        log.info("[Tool] getProblemScanSession status={}, round={}",
                session == null || session.getStatus() == null ? null : session.getStatus().getValue(),
                session == null ? null : session.getRound());
        return ProblemScanMcpConverter.toView(session);
    }

    /**
     * 开始二分查找（第一轮）。
     */
    @Tool(name = "startProblemScan",
            description = "开始查找导致问题的 Mod（二分法第一步）：收集当前已启用的根目录 Mod，校验文件状态后执行第一轮二分——"
                    + "把候选前半的 VPK 移动到 disabled 目录（真实改动文件），返回首轮会话（只有一个候选时直接 status=found）。"
                    + "仅在用户明确要求排查问题 Mod、且已确认当前启用 Mod 数量≥2 时调用；进行中不可重复开始。"
                    + "调用后要让用户启动游戏观察问题是否仍存在，再调用 submitProblemScanResult 提交反馈；放弃排查必须调用 restoreProblemScan。")
    public McpProblemScanSession startProblemScan() {
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        ProblemScanSession session = problemScanService.start(addonDir.toString());
        log.info("[Tool] startProblemScan status={}, round={}, candidates={}",
                session == null || session.getStatus() == null ? null : session.getStatus().getValue(),
                session == null ? null : session.getRound(),
                session == null || session.getCurrentCandidates() == null ? null : session.getCurrentCandidates().size());
        return ProblemScanMcpConverter.toView(session);
    }

    /**
     * 提交本轮用户反馈。
     */
    @Tool(name = "submitProblemScanResult",
            description = "提交用户的验证反馈并推进二分查找下一轮：result 只能是 still_exists（问题仍在）或 gone（问题已恢复正常）。"
                    + "still_exists 表示问题在仍启用的一半里，gone 表示问题在被临时禁用的一半里；只剩一个候选时会自动恢复全部 Mod 原状"
                    + "并标记 status=found、返回 suspiciousMod。仅会话进行中调用；调用后提示用户启动游戏验证新状态，直至定位或放弃。")
    public McpProblemScanSession submitProblemScanResult(
            @ToolParam(description = "用户反馈结果：still_exists（仍有问题）或 gone（已恢复正常）")
            String result) {
        if (result == null || result.isBlank()) {
            throw new IllegalArgumentException("result 不能为空：still_exists 或 gone");
        }
        ProblemScanSubmitResultEnum feedback = ProblemScanSubmitResultEnum.fromValue(
                result.trim().toLowerCase(Locale.ROOT));
        ProblemScanSession session = problemScanService.submit(feedback);
        log.info("[Tool] submitProblemScanResult result={}, status={}, round={}",
                feedback.getValue(),
                session == null || session.getStatus() == null ? null : session.getStatus().getValue(),
                session == null ? null : session.getRound());
        return ProblemScanMcpConverter.toView(session);
    }

    /**
     * 退出查找并恢复全部 Mod。
     */
    @Tool(name = "restoreProblemScan",
            description = "退出「问题 Mod 二分查找」：把所有被临时移动的 Mod 恢复为会话开始时的原始启用状态并删除会话，返回 status=restored。"
                    + "没有会话时也安全返回。写操作（移动文件）：用户放弃排查、或定位后需要恢复正常状态时调用。")
    public McpProblemScanSession restoreProblemScan() {
        ProblemScanSession session = problemScanService.restore();
        log.info("[Tool] restoreProblemScan status={}",
                session == null || session.getStatus() == null ? null : session.getStatus().getValue());
        return ProblemScanMcpConverter.toView(session);
    }

    /**
     * 通过 Steam 协议启动 L4D2。
     */
    @Tool(name = "launchL4d2",
            description = "通过 Steam 协议（steam://rungameid/550）调起《Left 4 Dead 2》游戏，只校验命令是否成功发起，不确认游戏是否真的启动。"
                    + "副作用：启动外部进程/Steam 客户端。仅在用户明确要求「启动游戏/开游戏」时调用。")
    public String launchL4d2() {
        boolean launched = problemScanService.launchGame();
        log.info("[Tool] launchL4d2 launched={}", launched);
        return launched ? "已通过 Steam 启动 Left 4 Dead 2，请等待游戏启动。" : "未能发起启动 Left 4 Dead 2 的命令。";
    }
}