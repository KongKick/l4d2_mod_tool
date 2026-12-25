package net.kick.bis.config;

/*
 * 文件职责：集中声明需要反射读写的领域模型的 GraalVM Native Image 反射绑定。
 * 所属层：app 层的配置类（Spring @Configuration），只服务原生镜像构建期。
 * 关键依赖：Spring AOT 的 @RegisterReflectionForBinding。
 * 数据流：无运行时数据流；仅在 AOT 构建期生成反射元数据。
 */

import net.kick.bis.api.dto.AiAgentConfigDTO;
import net.kick.bis.api.dto.AiAgentConfigDetailDTO;
import net.kick.bis.api.dto.AiAgentConfigOptionsDTO;
import net.kick.bis.api.dto.AiAgentConfigRenameRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigSaveRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigSummaryDTO;
import net.kick.bis.api.dto.AiAgentConfigToggleRequestDTO;
import net.kick.bis.api.dto.ConflictExportRequestDTO;
import net.kick.bis.api.dto.ConflictFileInfoDTO;
import net.kick.bis.api.dto.ConflictTextPreviewDTO;
import net.kick.bis.api.dto.ConflictTextPreviewRequestDTO;
import net.kick.bis.api.dto.ConflictTextSaveRequestDTO;
import net.kick.bis.api.dto.FileRestoreConflictDTO;
import net.kick.bis.api.dto.RewindChatSessionRequestDTO;
import net.kick.bis.api.dto.RewindChatSessionResponseDTO;
import net.kick.bis.api.dto.RewindFileRestoreDTO;
import net.kick.bis.api.dto.UpdateCheckResultDTO;
import net.kick.bis.api.dto.UpdateDownloadRequestDTO;
import net.kick.bis.api.dto.UpdateMirrorDTO;
import net.kick.bis.api.dto.UpdateProgressDTO;
import net.kick.bis.api.dto.VpkBspBoundsDTO;
import net.kick.bis.api.dto.VpkBspClassCountDTO;
import net.kick.bis.api.dto.VpkBspEntityDTO;
import net.kick.bis.api.dto.VpkBspLumpDTO;
import net.kick.bis.api.dto.VpkBspPreviewDTO;
import net.kick.bis.api.dto.VpkBspPropertyDTO;
import net.kick.bis.api.dto.VpkBspTextureDTO;
import net.kick.bis.api.dto.VpkNavAreaDTO;
import net.kick.bis.api.dto.VpkNavBoundsDTO;
import net.kick.bis.api.dto.VpkNavLadderDTO;
import net.kick.bis.api.dto.VpkNavPreviewDTO;
import net.kick.bis.api.dto.VpkModelBoneDTO;
import net.kick.bis.api.dto.VpkModelMaterialDTO;
import net.kick.bis.api.dto.VpkModelMeshDTO;
import net.kick.bis.api.dto.VpkModelPartDTO;
import net.kick.bis.api.dto.VpkModelPreviewDTO;
import net.kick.bis.api.dto.VpkObjExportRequestDTO;
import net.kick.bis.api.dto.VpkPhyInfoDTO;
import net.kick.bis.api.dto.VpkPhySolidDTO;
import net.kick.bis.api.dto.VpkCommitResultResponseDTO;
import net.kick.bis.api.dto.VpkContentResponseDTO;
import net.kick.bis.api.dto.VpkEditFileResponseDTO;
import net.kick.bis.api.dto.VpkEditSessionRequestDTO;
import net.kick.bis.api.dto.VpkEditSessionResponseDTO;
import net.kick.bis.api.dto.VpkEntryDTO;
import net.kick.bis.api.dto.VpkNutExportRequestDTO;
import net.kick.bis.api.dto.VpkPcfComponentDTO;
import net.kick.bis.api.dto.VpkPcfPreviewDTO;
import net.kick.bis.api.dto.VpkPcfPropertyDTO;
import net.kick.bis.api.dto.VpkPcfSystemDTO;
import net.kick.bis.api.dto.VpkTextFileDTO;
import net.kick.bis.api.dto.VpkTextSaveRequestDTO;
import net.kick.bis.api.dto.VpkVtfPreviewDTO;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowApplyResult;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowPlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowApplyResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowPlan;
import net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj.McpWorkflowSnapshot;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.model.valobj.GameDirHistoryEntry;
import net.kick.bis.domain.conflict.model.valobj.ConflictFileInfo;
import net.kick.bis.domain.conflict.model.valobj.ConflictGroup;
import net.kick.bis.domain.conflict.model.valobj.ConflictResult;
import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;
import net.kick.bis.domain.conflict.model.valobj.ConflictVpk;
import net.kick.bis.domain.dataDir.model.valobj.DataDirStatus;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.domain.download.model.valobj.DownloadTask;
import net.kick.bis.domain.download.model.valobj.DownloadTaskDetail;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCleanResult;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceScanResult;
import net.kick.bis.domain.minidump.model.valobj.MinidumpResult;
import net.kick.bis.domain.mod.model.valobj.ModelStat;
import net.kick.bis.domain.mod.model.valobj.ModelStatsResult;
import net.kick.bis.domain.mod.model.valobj.ModModelStats;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationStatus;
import net.kick.bis.domain.network.model.valobj.NetworkIpOption;
import net.kick.bis.domain.network.model.valobj.NetworkProxySettings;
import net.kick.bis.domain.network.model.valobj.NetworkProxyTestResult;
import net.kick.bis.domain.recycle.model.valobj.RecycleManifest;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestorePlan;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestoreResult;
import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.model.valobj.ServerConfigEntry;
import net.kick.bis.domain.server.model.valobj.ServerConfigExport;
import net.kick.bis.domain.server.model.valobj.ServerImportResult;
import net.kick.bis.domain.server.model.valobj.ServerStatus;
import net.kick.bis.domain.server.model.valobj.ServerStorage;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotManifest;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotProgress;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreAction;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestorePlan;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreResult;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.domain.spray.model.valobj.SprayExportResult;
import net.kick.bis.domain.spray.model.valobj.SprayInstallResult;
import net.kick.bis.domain.spray.model.valobj.SprayPreview;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.model.valobj.UpdateMirror;
import net.kick.bis.domain.update.model.valobj.UpdateProgress;
import net.kick.bis.domain.vpk.model.valobj.VpkBspBounds;
import net.kick.bis.domain.vpk.model.valobj.VpkBspClassCount;
import net.kick.bis.domain.vpk.model.valobj.VpkBspEntity;
import net.kick.bis.domain.vpk.model.valobj.VpkBspLump;
import net.kick.bis.domain.vpk.model.valobj.VpkBspPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkBspProperty;
import net.kick.bis.domain.vpk.model.valobj.VpkBspTexture;
import net.kick.bis.domain.vpk.model.valobj.VpkNavArea;
import net.kick.bis.domain.vpk.model.valobj.VpkNavBounds;
import net.kick.bis.domain.vpk.model.valobj.VpkNavLadder;
import net.kick.bis.domain.vpk.model.valobj.VpkNavPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkModelBone;
import net.kick.bis.domain.vpk.model.valobj.VpkModelMaterial;
import net.kick.bis.domain.vpk.model.valobj.VpkModelMesh;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPart;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPhyInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkPhySolid;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkContent;
import net.kick.bis.domain.vpk.model.valobj.VpkContentEntry;
import net.kick.bis.domain.vpk.model.valobj.VpkEditFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkEditSessionInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfComponent;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfProperty;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfSystem;
import net.kick.bis.domain.vpk.model.valobj.VpkTextFile;
import net.kick.bis.domain.vpk.model.valobj.VpkUnpackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;
import net.kick.bis.domain.watchLater.model.valobj.WatchLaterItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailExtras;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopList;
import net.kick.bis.domain.workshop.model.valobj.WorkshopListItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;
import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslationResult;
import net.kick.bis.domain.workshop.model.valobj.WorkshopUpdateResult;

import net.kick.bis.infrastructure.dao.ProblemScanJsonMigration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

/**
 * GraalVM Native Image 反射提示。
 *
 * <p>Spring AOT 只自动登记 Controller 的入参与返回值；以下模型不在该范围内，必须显式登记，
 * 否则 native 版会被静默跳过，表现为字段全为 null（不报错）。目前依赖反射读写的场景：
 * <ul>
 *   <li>转换器的 {@code BeanUtils.copyProperties}：源对象是领域 valobj，不是 Controller 返回值</li>
 *   <li>Jackson 手工读写：旧 JSON 迁移、snapshot manifest、下载 SSE</li>
 * </ul>
 *
 * <p>生命周期：Spring 配置类单例（proxyBeanMethods = false），本身无运行时行为。
 * 线程安全：无状态，不存在并发问题。
 *
 * <p>持有的可变状态：无。
 */
// TODO(重构): 反射登记清单需要人工与各 Converter/Store 的模型保持同步，新增模型时漏登记在 native 下只会静默读空；
// 建议改为在每个 Converter 上加 @RegisterReflectionForBinding，或加一个覆盖性测试。
@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(NativeHintsConfig.AgentResourceHints.class)
@RegisterReflectionForBinding({
        // ===== Jackson 持久化 / 旧 JSON 迁移 =====
        Config.class,
        GameDirHistoryEntry.class,
        TagEntry.class,
        ServerStorage.class,
        SavedServer.class,
        RecentServer.class,
        ServerConfigExport.class,
        ServerConfigEntry.class,
        ProblemScanJsonMigration.LegacySession.class,
        ProblemScanJsonMigration.LegacyItem.class,
        SnapshotManifest.class,
        SnapshotManifest.AddonList.class,
        SnapshotManifest.Item.class,
        SnapshotManifest.Sidecar.class,
        SnapshotProgress.class,
        DownloadTask.class,
        RecycleManifest.class,
        RecycleManifest.PayloadFile.class,
        RecycleManifest.ModPayload.class,
        RecycleManifest.LoadOrderEntry.class,
        RecycleManifest.SnapshotPayload.class,
        WorkshopMeta.class,

        // ===== BeanUtils.copyProperties 的源对象（领域 valobj） =====
        // 数据目录
        DataDirStatus.class,
        // Agent 配置（BeanUtils 复制的是内部类 Agent，嵌套类必须单独登记）
        AiAgentConfigTableVO.class,
        AiAgentConfigTableVO.Agent.class,
        // Agent 配置持久化（ObjectMapper 读写完整配置 JSON）与配置管理接口 DTO
        AiAgentConfigTableVO.Module.class,
        AiAgentConfigTableVO.Module.Agent.class,
        AiAgentConfigTableVO.Module.AiApi.class,
        AiAgentConfigTableVO.Module.ChatModel.class,
        AiAgentConfigTableVO.Module.ChatModel.Skill.class,
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.class,
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.LocalParameters.class,
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.SSEServerParameters.class,
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StreamableHTTPServerParameters.class,
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters.class,
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters.ServerParameters.class,
        AiAgentConfigTableVO.Module.AgentWorkflow.class,
        AiAgentConfigTableVO.Module.AgentWorkflowConnection.class,
        AiAgentConfigTableVO.Module.Runner.class,
        // AI 工作流编排：领域命令/结果 + 本地工具入参出参（Spring AI 生成 Schema 与反序列化）
        AiAgentWorkflowPlan.class,
        AiAgentWorkflowApplyResult.class,
        McpWorkflowPlan.class,
        McpWorkflowPlan.AgentSpec.class,
        McpWorkflowPlan.WorkflowSpec.class,
        McpWorkflowSnapshot.class,
        McpWorkflowSnapshot.AgentSummary.class,
        McpWorkflowSnapshot.WorkflowSummary.class,
        McpWorkflowApplyResult.class,
        AiAgentConfigDTO.class,
        AiAgentConfigDTO.Agent.class,
        AiAgentConfigDTO.Module.class,
        AiAgentConfigDTO.Module.Agent.class,
        AiAgentConfigDTO.Module.AiApi.class,
        AiAgentConfigDTO.Module.ChatModel.class,
        AiAgentConfigDTO.Module.ChatModel.Skill.class,
        AiAgentConfigDTO.Module.ChatModel.ToolMcp.class,
        AiAgentConfigDTO.Module.ChatModel.ToolMcp.LocalParameters.class,
        AiAgentConfigDTO.Module.ChatModel.ToolMcp.SSEServerParameters.class,
        AiAgentConfigDTO.Module.ChatModel.ToolMcp.StreamableHTTPServerParameters.class,
        AiAgentConfigDTO.Module.ChatModel.ToolMcp.StdioServerParameters.class,
        AiAgentConfigDTO.Module.ChatModel.ToolMcp.StdioServerParameters.ServerParameters.class,
        AiAgentConfigDTO.Module.AgentWorkflow.class,
        AiAgentConfigDTO.Module.AgentWorkflowConnection.class,
        AiAgentConfigDTO.Module.Runner.class,
        AiAgentConfigDetailDTO.class,
        AiAgentConfigRenameRequestDTO.class,
        AiAgentConfigSaveRequestDTO.class,
        AiAgentConfigToggleRequestDTO.class,
        AiAgentConfigSummaryDTO.class,
        AiAgentConfigOptionsDTO.class,
        AiAgentConfigOptionsDTO.McpServiceDTO.class,
        AiAgentConfigOptionsDTO.McpToolDTO.class,
        // 会话回滚与文件恢复接口 DTO（含 restoreFiles / fileRestore 新增字段访问器）
        RewindChatSessionRequestDTO.class,
        RewindChatSessionResponseDTO.class,
        RewindFileRestoreDTO.class,
        FileRestoreConflictDTO.class,
        // 冲突检测
        ConflictResult.class,
        ConflictGroup.class,
        ConflictVpk.class,
        ConflictTextPreview.class,
        ConflictFileInfo.class,
        // 冲突文件文本预览 / 保存接口 DTO（含新增 encodingId / newline 字段的访问器）
        ConflictTextPreviewDTO.class,
        ConflictTextPreviewRequestDTO.class,
        ConflictTextSaveRequestDTO.class,
        // 冲突文件多格式预览 / 替换 / 导出接口 DTO
        ConflictFileInfoDTO.class,
        ConflictExportRequestDTO.class,
        // 下载
        DownloadDeleteResult.class,
        DownloadTaskDetail.class,
        // 网络加速
        NetworkAccelerationStatus.class,
        NetworkIpOption.class,
        // 网络代理
        NetworkProxySettings.class,
        NetworkProxyTestResult.class,
        // 数据清理
        MaintenanceScanResult.class,
        MaintenanceCleanResult.class,
        // Minidump（含嵌套结构）
        MinidumpResult.class,
        MinidumpResult.SystemInfo.class,
        MinidumpResult.ExceptionInfo.class,
        MinidumpResult.ThreadInfo.class,
        MinidumpResult.ModuleInfo.class,
        MinidumpResult.MemoryRange.class,
        MinidumpResult.RawStream.class,
        // 模型统计
        ModelStatsResult.class,
        ModelStat.class,
        ModModelStats.class,
        // 回收站
        RecycleRestorePlan.class,
        RecycleRestorePlan.PlanItem.class,
        RecycleRestoreResult.class,
        // 服务器
        ServerStatus.class,
        ServerImportResult.class,
        // 快照
        SnapshotSummary.class,
        SnapshotRestorePlan.class,
        SnapshotRestoreAction.class,
        SnapshotRestoreResult.class,
        // 喷漆
        SprayPreview.class,
        SprayExportResult.class,
        SprayInstallResult.class,
        // VPK 打包
        VpkUnpackResult.class,
        VpkPackResult.class,
        VpkVtfPreview.class,
        VpkPcfPreview.class,
        VpkPcfSystem.class,
        VpkPcfComponent.class,
        VpkPcfProperty.class,
        VpkBspPreview.class,
        VpkBspBounds.class,
        VpkBspProperty.class,
        VpkBspClassCount.class,
        VpkBspEntity.class,
        VpkBspTexture.class,
        VpkBspLump.class,
        VpkNavPreview.class,
        VpkNavArea.class,
        VpkNavLadder.class,
        VpkNavBounds.class,
        VpkModelPreview.class,
        VpkModelBone.class,
        VpkModelPart.class,
        VpkModelMesh.class,
        VpkModelMaterial.class,
        VpkPhyInfo.class,
        VpkPhySolid.class,
        // VPK 浏览 / 编辑（VpkDtoConverter 用 BeanUtils 复制领域对象）
        VpkContent.class,
        VpkContentEntry.class,
        VpkTextFile.class,
        VpkEditSessionInfo.class,
        VpkEditFileInfo.class,
        VpkCommitResult.class,
        // VPK 浏览 / 编辑接口 DTO（含新增字段的 getter/setter，native 下显式登记）
        VpkContentResponseDTO.class,
        VpkEntryDTO.class,
        VpkTextFileDTO.class,
        VpkEditSessionRequestDTO.class,
        VpkEditSessionResponseDTO.class,
        VpkTextSaveRequestDTO.class,
        VpkNutExportRequestDTO.class,
        VpkEditFileResponseDTO.class,
        VpkCommitResultResponseDTO.class,
        VpkVtfPreviewDTO.class,
        VpkPcfPreviewDTO.class,
        VpkPcfSystemDTO.class,
        VpkPcfComponentDTO.class,
        VpkPcfPropertyDTO.class,
        VpkBspPreviewDTO.class,
        VpkBspBoundsDTO.class,
        VpkBspPropertyDTO.class,
        VpkBspClassCountDTO.class,
        VpkBspEntityDTO.class,
        VpkBspTextureDTO.class,
        VpkBspLumpDTO.class,
        VpkNavPreviewDTO.class,
        VpkNavAreaDTO.class,
        VpkNavLadderDTO.class,
        VpkNavBoundsDTO.class,
        VpkModelPreviewDTO.class,
        VpkModelBoneDTO.class,
        VpkModelPartDTO.class,
        VpkModelMeshDTO.class,
        VpkModelMaterialDTO.class,
        VpkPhyInfoDTO.class,
        VpkPhySolidDTO.class,
        VpkObjExportRequestDTO.class,
        // 工坊
        WorkshopItem.class,
        WorkshopGroup.class,
        WorkshopListItem.class,
        WorkshopList.class,
        WorkshopDetailView.class,
        WorkshopDetailExtras.class,
        WorkshopTranslationResult.class,
        WorkshopUpdateResult.class,
        // 稍后再看（WatchLaterDtoConverter 用 BeanUtils 双向复制：DTO ↔ 领域对象）
        WatchLaterItem.class,
        // MyBatis-Plus 条件构造器：SQL 参数绑定时会反射读取 paramNameValuePairs，
        // 漏登记在 native 下表现为 delete/update 时报 MissingReflectionRegistrationError
        AbstractWrapper.class,
        QueryWrapper.class,
        // 版本检查（Converter 用 BeanUtils 复制领域结果）
        UpdateCheckResult.class,
        UpdateMirror.class,
        UpdateProgress.class,
        // 更新接口 DTO：UpdateMirrorDTO 新增 label/direct 字段，
        // 必须显式登记，避免 native 下 Jackson 只看到旧的 url/latencyMs 两个属性
        UpdateCheckResultDTO.class,
        UpdateMirrorDTO.class,
        UpdateDownloadRequestDTO.class,
        UpdateProgressDTO.class,
})
public class NativeHintsConfig {

    /**
     * classpath:agent/ 下的 YAML 智能体种子与技能资源必须显式登记进原生镜像。
     *
     * <p>Spring AOT 只会自动包含 application*.yml 等配置，不会包含业务目录里的 YAML；
     * 而 {@code spring.config.import: optional:classpath:agent/...} 在找不到资源时静默跳过，
     * 导致 native 版首次启动空库时没有任何初始智能体。用通配符登记整个 agent 目录，
     * 后续新增的 YAML 智能体或 agent/skills 资源也会自动打进镜像。
     */
    static class AgentResourceHints implements RuntimeHintsRegistrar {

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            hints.resources().registerPattern("agent/**");
        }
    }
}
