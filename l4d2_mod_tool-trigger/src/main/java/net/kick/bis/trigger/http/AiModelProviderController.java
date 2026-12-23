package net.kick.bis.trigger.http;

/*
 * 文件职责：模型配置库 HTTP 接口——主表 CRUD、子表模型增删与引用删除保护。
 * 所属层：trigger / 接口层。
 * 关键依赖：IAiModelProviderService、DTO。
 * 数据流：请求 DTO → 领域对象 → IAiModelProviderService → ai_model_provider / ai_model 表 → 脱敏 DTO。
 * 注意：接口永不返回 API Key 明文，仅返回 apiKeySet 布尔标记。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.api.dto.AiModelProviderDTO;
import net.kick.bis.api.dto.AiModelProviderSaveRequestDTO;
import net.kick.bis.api.dto.AiModelRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.agent.model.valobj.AiModelProvider;
import net.kick.bis.domain.agent.model.valobj.AiModelProviderMutationResult;
import net.kick.bis.domain.agent.service.IAiModelProviderService;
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

import java.util.ArrayList;
import java.util.List;

/**
 * 模型配置库接口。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/aiAgent/modelProviders")
public class AiModelProviderController {

    @Autowired
    private IAiModelProviderService modelProviderService;

    @GetMapping
    public Response<List<AiModelProviderDTO>> listProviders() {
        List<AiModelProviderDTO> list = new ArrayList<>();
        for (AiModelProvider provider : modelProviderService.listProviders()) {
            list.add(toDTO(provider, List.of()));
        }
        return Response.success(list);
    }

    @GetMapping("/{id}")
    public Response<AiModelProviderDTO> getProvider(@PathVariable("id") Long id) {
        return Response.success(toDTO(modelProviderService.getProvider(id), List.of()));
    }

    @PostMapping
    public Response<AiModelProviderDTO> createProvider(@RequestBody AiModelProviderSaveRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        AiModelProvider provider = AiModelProvider.builder()
                .name(requestDTO.getName())
                .baseUrl(requestDTO.getBaseUrl())
                .apiKey(requestDTO.getApiKey())
                .completionsPath(requestDTO.getCompletionsPath())
                .embeddingsPath(requestDTO.getEmbeddingsPath())
                .models(requestDTO.getModels())
                .build();
        AiModelProviderMutationResult result = modelProviderService.createProvider(provider);
        return Response.success(toDTO(result.getProvider(), result.getWarnings()));
    }

    @PutMapping("/{id}")
    public Response<AiModelProviderDTO> updateProvider(@PathVariable("id") Long id,
                                                       @RequestBody AiModelProviderSaveRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        AiModelProviderMutationResult result = modelProviderService.updateProvider(
                id, requestDTO.getName(), requestDTO.getBaseUrl(), requestDTO.getApiKey(),
                requestDTO.getClearApiKey(), requestDTO.getCompletionsPath(), requestDTO.getEmbeddingsPath());
        return Response.success(toDTO(result.getProvider(), result.getWarnings()));
    }

    @DeleteMapping("/{id}")
    public Response<Boolean> deleteProvider(@PathVariable("id") Long id) {
        return Response.success(modelProviderService.deleteProvider(id));
    }

    @PostMapping("/{id}/models")
    public Response<AiModelProviderDTO> addModel(@PathVariable("id") Long id,
                                                 @RequestBody AiModelRequestDTO requestDTO) {
        if (requestDTO == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        AiModelProviderMutationResult result = modelProviderService.addModel(id, requestDTO.getModelName());
        return Response.success(toDTO(result.getProvider(), result.getWarnings()));
    }

    @DeleteMapping("/{id}/models")
    public Response<AiModelProviderDTO> deleteModel(@PathVariable("id") Long id,
                                                    @RequestParam("modelName") String modelName) {
        AiModelProviderMutationResult result = modelProviderService.deleteModel(id, modelName);
        return Response.success(toDTO(result.getProvider(), result.getWarnings()));
    }

    private AiModelProviderDTO toDTO(AiModelProvider provider, List<String> warnings) {
        AiModelProviderDTO dto = new AiModelProviderDTO();
        if (provider == null) {
            return dto;
        }
        dto.setId(provider.getId());
        dto.setName(provider.getName());
        dto.setBaseUrl(provider.getBaseUrl());
        dto.setApiKeySet(StringUtils.isNotBlank(provider.getApiKey()));
        dto.setCompletionsPath(provider.getCompletionsPath());
        dto.setEmbeddingsPath(provider.getEmbeddingsPath());
        dto.setModels(provider.getModels() == null ? new ArrayList<>() : new ArrayList<>(provider.getModels()));
        dto.setWarnings(warnings == null ? new ArrayList<>() : new ArrayList<>(warnings));
        return dto;
    }
}