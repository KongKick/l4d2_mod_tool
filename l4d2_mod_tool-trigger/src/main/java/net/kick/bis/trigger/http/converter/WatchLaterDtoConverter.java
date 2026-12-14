package net.kick.bis.trigger.http.converter;

/*
 * 文件职责：稍后再看 领域模型 ↔ API DTO 的映射。
 * 所属层：trigger / 接口层转换器。
 * 关键依赖：WatchLaterItem、WatchLaterItemDTO、WatchLaterListDTO。
 * 数据流：Controller → 本类 → 领域模型 / DTO。
 */

import net.kick.bis.api.dto.WatchLaterItemDTO;
import net.kick.bis.api.dto.WatchLaterListDTO;
import net.kick.bis.domain.watchLater.model.valobj.WatchLaterItem;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 稍后再看条目的领域模型与 DTO 映射。
 *
 * <p>字段一一对应，直接用 BeanUtils 拷贝；列表逐项转换并同时给出总数。
 */
@Component
public class WatchLaterDtoConverter {

    /** 单条；null 入参返回 null */
    public WatchLaterItemDTO toDTO(WatchLaterItem item) {
        if (item == null) {
            return null;
        }
        WatchLaterItemDTO dto = new WatchLaterItemDTO();
        BeanUtils.copyProperties(item, dto);
        return dto;
    }

    /** 列表；null 入参返回空列表 */
    public List<WatchLaterItemDTO> toDTOList(List<WatchLaterItem> items) {
        List<WatchLaterItemDTO> result = new ArrayList<>();
        if (items == null) {
            return result;
        }
        for (WatchLaterItem item : items) {
            result.add(toDTO(item));
        }
        return result;
    }

    /** 列表响应；条目为空时 total 为 0 */
    public WatchLaterListDTO toListDTO(List<WatchLaterItem> items) {
        List<WatchLaterItemDTO> dtoList = toDTOList(items);
        return WatchLaterListDTO.builder()
                .items(dtoList)
                .total(dtoList.size())
                .build();
    }

    /** 新增请求 DTO → 领域模型；null 入参返回 null */
    public WatchLaterItem toItem(WatchLaterItemDTO dto) {
        if (dto == null) {
            return null;
        }
        WatchLaterItem item = new WatchLaterItem();
        BeanUtils.copyProperties(dto, item);
        return item;
    }
}