package net.kick.bis.trigger.http;

/*
 * 文件职责：AI 智能体配置管理 HTTP 接口，提供配置列表/详情/保存应用/重新应用与可选项查询。
 * 所属层：trigger / 接口层，实现 api 模块的 IAiAgentConfigApi 契约。
 * 关键依赖：domain 的 IAiAgentConfigService、AiAgentOptionsService，本模块的 AiAgentConfigDtoConverter。
 * 数据流：请求 DTO → 转换为领域配置 → IAiAgentConfigService → ai_agent_config 表 + AgentRuntimeRegistry → 脱敏 DTO。
 * 注意：配置详情与保存接口永不返回 apiKey 明文；导入解析接口会单独返回导入文件里的密钥字段供前端表单回填，不写日志。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.api.IAiAgentConfigApi;
import net.kick.bis.api.dto.AiAgentConfigCustomRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigDetailDTO;
import net.kick.bis.api.dto.AiAgentConfigExportRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigImportDTO;
import net.kick.bis.api.dto.AiAgentConfigImportRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigOptionsDTO;
import net.kick.bis.api.dto.AiAgentConfigRenameRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigSaveRequestDTO;
import net.kick.bis.api.dto.AiAgentConfigSummaryDTO;
import net.kick.bis.api.dto.AiAgentConfigToggleRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigCustomUpdate;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.service.IAiAgentConfigService;
import net.kick.bis.domain.agent.service.config.AiAgentOptionsService;
import net.kick.bis.trigger.http.converter.AiAgentConfigDtoConverter;
import net.kick.bis.trigger.http.support.AiAgentConfigExporter;
import net.kick.bis.trigger.http.support.AiAgentConfigImporter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

/**
 * 智能体配置管理接口。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/aiAgent")
public class AiAgentConfigController implements IAiAgentConfigApi {

    @Autowired
    private IAiAgentConfigService aiAgentConfigService;

    @Autowired
    private AiAgentOptionsService aiAgentOptionsService;

    @Autowired
    private AiAgentConfigDtoConverter dtoConverter;

    @Autowired
    private AiAgentConfigExporter configExporter;

    @Autowired
    private AiAgentConfigImporter configImporter;

    @Override
    @GetMapping("/configs")
    public Response<List<AiAgentConfigSummaryDTO>> listConfigs() {
        List<AiAgentConfigSummaryDTO> list = aiAgentConfigService.listConfigs().stream()
                .filter(Objects::nonNull)
                .map(record -> {
                    AiAgentConfigTableVO.Agent agent = record.getConfig() == null ? null : record.getConfig().getAgent();
                    String agentId = agent == null ? null : agent.getAgentId();
                    if (StringUtils.isBlank(agentId)) {
                        return null;
                    }
                    AiAgentRuntime runtime = aiAgentConfigService.getRuntime(agentId);
                    return dtoConverter.toSummary(record, runtime, sourceOf(agentId));
                })
                .filter(Objects::nonNull)
                .toList();
        return Response.success(list);
    }

    @Override
    @GetMapping("/configs/{agentId}")
    public Response<AiAgentConfigDetailDTO> getConfig(@PathVariable("agentId") String agentId) {
        AiAgentConfigRecord record = aiAgentConfigService.getConfig(agentId);
        if (record == null) {
            throw new IllegalArgumentException("智能体配置不存在：" + agentId);
        }
        return Response.success(dtoConverter.toDetail(record, aiAgentConfigService.getRuntime(agentId), sourceOf(agentId)));
    }

    @Override
    @PutMapping("/configs/{agentId}")
    public Response<AiAgentConfigDetailDTO> saveConfig(@PathVariable("agentId") String agentId,
                                                       @RequestBody AiAgentConfigSaveRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        AiAgentConfigTableVO config = dtoConverter.toDomainConfig(requestDTO.getConfig());
        AiAgentConfigRecord saved = aiAgentConfigService.saveAndApply(
                agentId, config, requestDTO.getApiKey(),
                requestDTO.getClearApiKey(), requestDTO.getExpectedRevision(),
                requestDTO.getInheritFromAgentId());
        // toDetail 会主动清空 apiKey，响应不回传明文密钥
        return Response.success(dtoConverter.toDetail(saved, aiAgentConfigService.getRuntime(agentId), sourceOf(agentId)));
    }

    @Override
    @PostMapping("/configs/{agentId}/apply")
    public Response<AiAgentConfigDetailDTO> applyConfig(@PathVariable("agentId") String agentId) {
        AiAgentConfigRecord applied = aiAgentConfigService.applySaved(agentId);
        return Response.success(dtoConverter.toDetail(applied, aiAgentConfigService.getRuntime(agentId), sourceOf(agentId)));
    }

    @Override
    @PostMapping("/configs/{agentId}/enabled")
    public Response<AiAgentConfigDetailDTO> setEnabled(@PathVariable("agentId") String agentId,
                                                       @RequestBody AiAgentConfigToggleRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        AiAgentConfigRecord updated = aiAgentConfigService.setEnabled(
                agentId, requestDTO.getEnabled(), requestDTO.getExpectedRevision());
        return Response.success(dtoConverter.toDetail(updated, aiAgentConfigService.getRuntime(agentId), sourceOf(agentId)));
    }

    @Override
    @PostMapping("/configs/{agentId}/name")
    public Response<AiAgentConfigDetailDTO> rename(@PathVariable("agentId") String agentId,
                                                   @RequestBody AiAgentConfigRenameRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        AiAgentConfigRecord updated = aiAgentConfigService.rename(
                agentId, requestDTO.getAgentName(), requestDTO.getExpectedRevision());
        return Response.success(dtoConverter.toDetail(updated, aiAgentConfigService.getRuntime(agentId), sourceOf(agentId)));
    }

    @Override
    @PutMapping("/configs/{agentId}/custom")
    public Response<AiAgentConfigDetailDTO> saveCustomConfig(@PathVariable("agentId") String agentId,
                                                             @RequestBody AiAgentConfigCustomRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        AiAgentConfigCustomUpdate update = AiAgentConfigCustomUpdate.builder()
                .agentName(requestDTO.getAgentName())
                .baseUrl(requestDTO.getBaseUrl())
                .apiKey(requestDTO.getApiKey())
                .clearApiKey(requestDTO.getClearApiKey())
                .completionsPath(requestDTO.getCompletionsPath())
                .embeddingsPath(requestDTO.getEmbeddingsPath())
                .model(requestDTO.getModel())
                .modelProviderId(requestDTO.getModelProviderId())
                .clearModelProvider(requestDTO.getClearModelProvider())
                .toolMcpList(dtoConverter.toToolMcpVOList(requestDTO.getToolMcpList()))
                .skillList(dtoConverter.toSkillVOList(requestDTO.getSkillList()))
                .expectedRevision(requestDTO.getExpectedRevision())
                .build();
        AiAgentConfigRecord updated = aiAgentConfigService.updateCustomConfig(agentId, update);
        return Response.success(dtoConverter.toDetail(updated, aiAgentConfigService.getRuntime(agentId), sourceOf(agentId)));
    }

    @Override
    @GetMapping("/configs/{agentId}/export")
    public Response<String> exportConfig(@PathVariable("agentId") String agentId,
                                         @RequestParam(value = "format", required = false) String format) {
        return Response.success(configExporter.export(requireSavedConfig(agentId), format));
    }

    @Override
    @PostMapping("/configs/{agentId}/export/file")
    public Response<String> exportConfigFile(@PathVariable("agentId") String agentId,
                                             @RequestBody AiAgentConfigExportRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        return Response.success(configExporter.writeFile(
                requireSavedConfig(agentId), requestDTO.getPath(), requestDTO.getFormat()));
    }

    @Override
    @PostMapping("/configs/import")
    public Response<AiAgentConfigImportDTO> importConfigText(@RequestBody AiAgentConfigImportRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        return Response.success(configImporter.parseText(requestDTO.getText(), requestDTO.getFormat()));
    }

    @Override
    @PostMapping("/configs/import/file")
    public Response<AiAgentConfigImportDTO> importConfigFile(@RequestBody AiAgentConfigImportRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        return Response.success(configImporter.parseFile(requestDTO.getPath(), requestDTO.getFormat()));
    }

    @Override
    @DeleteMapping("/configs/{agentId}")
    public Response<Boolean> deleteConfig(@PathVariable("agentId") String agentId,
                                          @RequestParam(value = "expectedRevision", required = false) Integer expectedRevision) {
        return Response.success(aiAgentConfigService.deleteCustom(agentId, expectedRevision));
    }

    private AiAgentConfigTableVO requireSavedConfig(String agentId) {
        AiAgentConfigRecord record = aiAgentConfigService.getConfig(agentId);
        if (record == null || record.getConfig() == null) {
            throw new IllegalArgumentException("智能体配置不存在：" + agentId);
        }
        return record.getConfig();
    }

    /** 配置来源：YAML 配置基础结构只读（模型接入、MCP、技能、展示名称与启用状态可自定义），CUSTOM 可完整编辑 */
    private String sourceOf(String agentId) {
        return aiAgentConfigService.isYamlConfigured(agentId) ? "YAML" : "CUSTOM";
    }

    @Override
    @GetMapping("/options")
    public Response<AiAgentConfigOptionsDTO> options() {
        return Response.success(dtoConverter.toOptions(
                aiAgentOptionsService.listLocalMcpServices(), aiAgentOptionsService.listPluginNames()));
    }
}