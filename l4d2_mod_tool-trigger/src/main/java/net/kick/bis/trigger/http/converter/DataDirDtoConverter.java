package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.DataDirResponseDTO;
import net.kick.bis.domain.dataDir.model.valobj.DataDirStatus;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

/**
 * 数据目录 领域模型 → API DTO 的映射。
 *
 * <p>mode 是枚举，DTO 用字符串契约值，因此忽略该字段后手动取值。
 */
@Component
public class DataDirDtoConverter {

    /**
     * 状态 → 响应 DTO。
     *
     * @param status 领域状态
     * @return 响应对象；入参为 null 时返回 null
     */
    public DataDirResponseDTO toResponseDTO(DataDirStatus status) {
        if (status == null) {
            return null;
        }
        DataDirResponseDTO dto = new DataDirResponseDTO();
        BeanUtils.copyProperties(status, dto, "mode");
        dto.setMode(status.getMode() == null ? null : status.getMode().getValue());
        return dto;
    }
}
