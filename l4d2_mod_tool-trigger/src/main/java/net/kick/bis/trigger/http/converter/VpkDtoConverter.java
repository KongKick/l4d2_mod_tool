package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.VpkPackResultDTO;
import net.kick.bis.api.dto.VpkUnpackResultDTO;
import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkUnpackResult;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

/**
 * VPK 工具领域模型 → API DTO 的映射。
 *
 * <p>解包 / 打包结果字段与 DTO 一一对应，直接拷贝。
 */
@Component
public class VpkDtoConverter {

    /** 解包结果；null 入参返回 null */
    public VpkUnpackResultDTO toUnpackResultDTO(VpkUnpackResult result) {
        if (result == null) {
            return null;
        }
        VpkUnpackResultDTO resultDTO = new VpkUnpackResultDTO();
        BeanUtils.copyProperties(result, resultDTO);
        return resultDTO;
    }

    /** 打包结果；null 入参返回 null */
    public VpkPackResultDTO toPackResultDTO(VpkPackResult result) {
        if (result == null) {
            return null;
        }
        VpkPackResultDTO resultDTO = new VpkPackResultDTO();
        BeanUtils.copyProperties(result, resultDTO);
        return resultDTO;
    }
}
