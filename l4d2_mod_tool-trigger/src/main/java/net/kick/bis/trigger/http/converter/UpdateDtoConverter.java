package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.UpdateCheckResultDTO;
import net.kick.bis.domain.update.model.valobj.UpdateCheckResult;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

/**
 * 版本检查结果 领域模型 → API DTO 的映射。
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
}
