package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.UpdateCheckResultDTO;
import net.kick.bis.api.dto.UpdateMirrorDTO;
import net.kick.bis.api.dto.UpdateProgressDTO;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import net.kick.bis.domain.update.model.valobj.UpdateMirror;
import net.kick.bis.domain.update.model.valobj.UpdateProgress;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 版本检查结果 / 下载进度 领域模型 → API DTO 的映射。
 */
@Component
public class UpdateDtoConverter {

    /**
     * 检查结果 → 响应 DTO。
     *
     * <p>BeanUtils 会把 state 枚举直接拷成字符串（枚举名），因此忽略 state 后用枚举的 value 覆盖，
     * 保证前端拿到的始终是小写契约值。
     *
     * @param result 领域结果；null 入参返回 null
     * @return 响应 DTO
     */
    public UpdateCheckResultDTO toResultDTO(UpdateCheckResult result) {
        if (result == null) {
            return null;
        }
        UpdateCheckResultDTO dto = new UpdateCheckResultDTO();
        BeanUtils.copyProperties(result, dto, "state");
        dto.setState(result.getState() == null ? null : result.getState().getValue());
        return dto;
    }

    /**
     * 下载进度 → 响应 DTO。
     *
     * @param progress 领域进度；null 入参返回 null
     * @return 响应 DTO
     */
    public UpdateProgressDTO toProgressDTO(UpdateProgress progress) {
        if (progress == null) {
            return null;
        }
        UpdateProgressDTO dto = new UpdateProgressDTO();
        BeanUtils.copyProperties(progress, dto);
        return dto;
    }

    /**
     * 下载源列表 → 响应 DTO。
     *
     * @param mirrors 领域下载源列表；null 或空返回空列表
     * @return 与入参顺序一致的 DTO 列表
     */
    public List<UpdateMirrorDTO> toMirrorDTOList(List<UpdateMirror> mirrors) {
        if (mirrors == null || mirrors.isEmpty()) {
            return List.of();
        }
        return mirrors.stream()
                .map(mirror -> UpdateMirrorDTO.builder()
                        .label(mirror.getLabel())
                        .url(mirror.getUrl())
                        .direct(mirror.isDirect())
                        .latencyMs(mirror.getLatencyMs())
                        .build())
                .toList();
    }
}
