package net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IModelStatsService（扫描全部 Mod 的模型面数统计）包装成 AI 可调用的只读 @Tool 方法。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 modelStatsMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.converter.ModelStatsMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.modelStatsMcpService.valobj.McpModelStatsResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.model.valobj.ModelStatsResult;
import net.kick.bis.domain.mod.service.IModelStatsService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

import java.nio.file.Path;

/**
 * 模型面数统计本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "模型统计", summary = "统计 Mod 模型面数与资源占用")
@Service
@RequiredArgsConstructor
public class ModelStatsMcpService {

    private final IModelStatsService modelStatsService;
    private final IConfigStore configStore;

    /**
     * 扫描全部 Mod 的模型统计。
     */
    @Tool(name = "scanModelStats",
            description = "扫描本机全部 Mod 的 VPK，并行解析其中的 Source 模型并统计 LOD0 顶点数与三角面数：返回 Mod 总数、模型总数、"
                    + "合计顶点/三角面、耗时，以及按三角面降序的面数最高的前 30 个 Mod（每个 Mod 附带面数最高的前 5 个模型路径与面数，"
                    + "解析失败的 Mod 带原因说明）。只读但需要遍历全部 VPK，可能耗时数秒并占用较多 CPU；"
                    + "用户问『哪个 Mod 最吃性能/模型面数最高』『我的 Mod 模型总面数多少』时调用。")
    public McpModelStatsResult scanModelStats() {
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        ModelStatsResult result = modelStatsService.scan(addonDir.toString());
        log.info("[Tool] scanModelStats totalMods={}, totalModels={}, totalTriangles={}",
                result == null ? null : result.getTotalMods(),
                result == null ? null : result.getTotalModels(),
                result == null ? null : result.getTotalTriangles());
        return ModelStatsMcpConverter.toResult(result);
    }
}