package net.kick.bis.trigger.http.converter;

/*
 * 文件职责：网络加速领域模型 → API DTO 的映射。
 * 所属层：trigger / 接口层（converter 子包）。
 * 关键依赖：NetworkAccelerationStatusDTO、NetworkIpOptionDTO、NetworkAccelerationStatus。
 * 数据流：NetworkAccelerationController 调用，只做字段复制与枚举字符串转换。
 */

import net.kick.bis.api.dto.NetworkAccelerationStatusDTO;
import net.kick.bis.api.dto.NetworkIpOptionDTO;
import net.kick.bis.domain.network.model.valobj.NetworkAccelerationStatus;
import net.kick.bis.domain.network.model.valobj.NetworkIpOption;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 网络加速状态转换器。
 */
@Component
public class NetworkAccelerationDtoConverter {

    /** 状态 → 响应 DTO；null 入参返回 null */
    public NetworkAccelerationStatusDTO toStatusDTO(NetworkAccelerationStatus status) {
        if (status == null) {
            return null;
        }
        NetworkAccelerationStatusDTO dto = new NetworkAccelerationStatusDTO();
        BeanUtils.copyProperties(status, dto, "mode", "candidates");
        dto.setMode(status.getMode() == null ? null : status.getMode().getValue());
        dto.setCandidates(toOptionDTOList(status.getCandidates()));
        return dto;
    }

    /** 候选列表逐项映射；null 返回空列表，前端无需处理 null */
    private List<NetworkIpOptionDTO> toOptionDTOList(List<NetworkIpOption> options) {
        List<NetworkIpOptionDTO> result = new ArrayList<>();
        if (options == null) {
            return result;
        }
        for (NetworkIpOption option : options) {
            NetworkIpOptionDTO dto = new NetworkIpOptionDTO();
            BeanUtils.copyProperties(option, dto);
            result.add(dto);
        }
        return result;
    }
}
