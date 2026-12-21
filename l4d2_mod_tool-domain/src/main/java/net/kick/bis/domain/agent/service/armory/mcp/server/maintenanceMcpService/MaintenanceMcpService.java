package net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IMaintenanceService（数据清理：扫描残留、按类别清理）包装成 AI 可调用的 @Tool 方法。
 * 安全：clean 属破坏性操作，尤其 recycle_bin 清理即彻底删除不可恢复；工具描述要求先 scan 并向用户确认类别。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 maintenanceMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.converter.MaintenanceMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.valobj.McpMaintenanceCleanResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.maintenanceMcpService.valobj.McpMaintenanceScanResult;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCleanResult;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceScanResult;
import net.kick.bis.domain.maintenance.service.IMaintenanceService;
import net.kick.bis.types.enums.MaintenanceCategoryEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据清理类本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "维护清理", summary = "扫描并清理应用残留文件")
@Service
@RequiredArgsConstructor
public class MaintenanceMcpService {

    private final IMaintenanceService maintenanceService;

    /**
     * 扫描可清理的残留，只读。
     *
     * @return 分类汇总
     */
    @Tool(name = "scanMaintenanceResidues",
            description = "扫描软件中「确定无用」的可清理残留，只读不改任何数据：返回每类的类别键、名称、说明、条目数、占用字节数、"
                    + "是否可清理和示例条目，以及合计条目数与可释放字节数。类别键：db_logical_deleted（数据库逻辑删除的冗余记录）、"
                    + "download_temp（下载失败残留的 .part 临时文件）、snapshot_temp（快照异常退出残留的临时目录）、"
                    + "recycle_bin（回收站条目，清理即彻底删除不可恢复）。"
                    + "用户问『软件有哪些垃圾可清』『占用空间大怎么清理』或想清理数据前，先调用本工具查看。")
    public McpMaintenanceScanResult scanMaintenanceResidues() {
        MaintenanceScanResult result = maintenanceService.scan();
        log.info("[Tool] scanMaintenanceResidues totalCount={}, totalBytes={}",
                result == null ? null : result.getTotalCount(),
                result == null ? null : result.getTotalBytes());
        return MaintenanceMcpConverter.toScanResult(result);
    }

    /**
     * 按类别执行清理。
     *
     * @param categories 类别键列表
     * @return 逐类清理结果
     */
    @Tool(name = "cleanMaintenanceResidues",
            description = "按类别清理数据残留：物理删除数据库逻辑删除行并 VACUUM（db_logical_deleted）、删除下载临时文件（download_temp）、"
                    + "删除快照临时目录（snapshot_temp）、彻底删除回收站条目（recycle_bin，删除后无法恢复）。"
                    + "某类失败不影响其他类，结果会逐项列出。高风险破坏性操作：调用前必须先调用 scanMaintenanceResidues 把各类别和影响告诉用户，"
                    + "得到用户明确同意后再调用；清理 recycle_bin 前必须单独强调无法恢复并再次确认。")
    public McpMaintenanceCleanResult cleanMaintenanceResidues(
            @ToolParam(description = "要清理的类别键列表，取值来自 scanMaintenanceResidues 返回的 categories[].key："
                    + "db_logical_deleted / download_temp / snapshot_temp / recycle_bin")
            List<String> categories) {
        if (categories == null || categories.isEmpty()) {
            throw new IllegalArgumentException("请至少指定一个要清理的类别：db_logical_deleted / download_temp / snapshot_temp / recycle_bin");
        }
        Set<String> validKeys = new LinkedHashSet<>();
        for (String category : categories) {
            if (category == null || category.isBlank()) {
                throw new IllegalArgumentException("清理类别不能为空");
            }
            MaintenanceCategoryEnum item = MaintenanceCategoryEnum.fromValue(category.trim());
            if (item == null) {
                throw new IllegalArgumentException("未知的清理类别：" + category
                        + "；可选值：db_logical_deleted / download_temp / snapshot_temp / recycle_bin");
            }
            validKeys.add(item.getValue());
        }
        MaintenanceCleanResult result = maintenanceService.clean(new ArrayList<>(validKeys));
        log.info("[Tool] cleanMaintenanceResidues categories={}, removedCount={}, freedBytes={}",
                validKeys,
                result == null ? null : result.getRemovedCount(),
                result == null ? null : result.getFreedBytes());
        return MaintenanceMcpConverter.toCleanResult(result);
    }
}