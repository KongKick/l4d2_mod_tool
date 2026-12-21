package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IConflictService（Mod 冲突检测）包装成 AI 可调用的 @Tool 方法。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 conflictMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.converter.ConflictMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj.McpConflictResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.conflict.model.valobj.ConflictResult;
import net.kick.bis.domain.conflict.service.IConflictService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Mod 冲突检测本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "冲突检测", summary = "检测 Mod 之间的文件与资源冲突")
@Service
@RequiredArgsConstructor
public class ConflictMcpService {

    private final IConflictService conflictService;
    private final IConfigStore configStore;

    /**
     * 扫描 addons 根目录与 workshop 下的全部 VPK，返回精简后的冲突结果。
     *
     * @return 冲突结果（最多前 20 组、每组最多 20 个文件路径）
     * 异常：未设置游戏目录或目录不存在抛 IllegalStateException；读取失败包装为 IllegalStateException
     * 副作用：只读（解析 VPK 目录树），不修改任何文件
     */
    @Tool(name = "checkConflicts",
            description = "检测玩家本机已安装的 Mod 之间的文件冲突：扫描 addons 根目录与创意工坊中的全部 VPK，"
                    + "按「VPK 内部相同路径被多个 Mod 同时提供」聚合冲突组，并按严重级别（CRITICAL / WARNING / INFO）排序返回。"
                    + "返回冲突组总数、扫描的 VPK 数、最多前 20 组冲突（每组含严重级别、冲突文件路径、涉及的 Mod 标题与 vpkPath）。"
                    + "用户问『我的 Mod 有没有冲突』『哪些 Mod 冲突了』时调用；"
                    + "返回的 vpkFiles[].path 和 files[] 可作为后续 readConflictText / previewConflict* / replaceConflictFile 的入参。")
    public McpConflictResult checkConflicts() {
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        try {
            ConflictResult result = conflictService.check(addonDir);
            log.info("[Tool] checkConflicts addonDir={}, scannedVpks={}, totalConflicts={}",
                    addonDir,
                    result == null ? null : result.getScannedVpks(),
                    result == null ? null : result.getTotalConflicts());
            return ConflictMcpConverter.toConflictResult(result);
        } catch (IOException e) {
            throw new IllegalStateException("冲突检测失败：" + e.getMessage(), e);
        }
    }
}