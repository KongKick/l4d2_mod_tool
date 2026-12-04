package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.ToolConfigResponseDTO;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

/**
 * 本地工具配置 领域模型 → API DTO 的映射。
 */
@Component
public class ToolConfigDtoConverter {

    /** 配置 → 响应 DTO；null 入参返回 null */
    public ToolConfigResponseDTO toResponseDTO(Config config) {
        if (config == null) {
            return null;
        }
        ToolConfigResponseDTO dto = new ToolConfigResponseDTO();
        BeanUtils.copyProperties(config, dto);
        return dto;
    }
}
