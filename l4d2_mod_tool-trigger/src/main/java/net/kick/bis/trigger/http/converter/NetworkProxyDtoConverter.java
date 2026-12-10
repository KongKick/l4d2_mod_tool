package net.kick.bis.trigger.http.converter;

/*
 * 文件职责：网络代理领域模型 → API DTO 的映射。
 * 所属层：trigger / 接口层（converter 子包）。
 * 关键依赖：NetworkProxyStatusDTO、NetworkProxyTestResultDTO。
 * 数据流：NetworkProxyController 调用，只做字段复制。
 */

import net.kick.bis.api.dto.NetworkProxyStatusDTO;
import net.kick.bis.api.dto.NetworkProxyTestResultDTO;
import net.kick.bis.domain.network.model.valobj.NetworkProxySettings;
import net.kick.bis.domain.network.model.valobj.NetworkProxyTestResult;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

/**
 * 网络代理 DTO 转换器。
 */
@Component
public class NetworkProxyDtoConverter {

    /** 设置 → 状态 DTO；null 入参返回 null */
    public NetworkProxyStatusDTO toStatusDTO(NetworkProxySettings settings) {
        if (settings == null) {
            return null;
        }
        NetworkProxyStatusDTO dto = new NetworkProxyStatusDTO();
        BeanUtils.copyProperties(settings, dto);
        return dto;
    }

    /** 测试结果 → DTO；null 入参返回 null */
    public NetworkProxyTestResultDTO toTestResultDTO(NetworkProxyTestResult result) {
        if (result == null) {
            return null;
        }
        NetworkProxyTestResultDTO dto = new NetworkProxyTestResultDTO();
        BeanUtils.copyProperties(result, dto);
        return dto;
    }
}
