package net.kick.bis.trigger.http.converter;

/*
 * 文件职责：数据清理的领域模型 ↔ API DTO 映射。
 * 所属层：trigger.http.converter。
 * 关键依赖：domain.maintenance 的 MaintenanceScanResult / MaintenanceCleanResult。
 * 数据流：扫描 / 清理结果统一在这里转换，Controller 只做参数校验与调用。
 */

import net.kick.bis.api.dto.MaintenanceCategoryDTO;
import net.kick.bis.api.dto.MaintenanceCleanResultDTO;
import net.kick.bis.api.dto.MaintenanceScanResultDTO;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCategory;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCleanResult;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceScanResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据清理结果映射。
 */
@Component
public class MaintenanceDtoConverter {

    /**
     * 扫描结果 → DTO。
     *
     * @param result 领域结果
     * @return DTO；null 入参返回 null
     */
    public MaintenanceScanResultDTO toScanResultDTO(MaintenanceScanResult result) {
        if (result == null) {
            return null;
        }
        List<MaintenanceCategoryDTO> categories = new ArrayList<>();
        for (MaintenanceCategory category : result.getCategories()) {
            categories.add(MaintenanceCategoryDTO.builder()
                    .key(category.getKey())
                    .label(category.getLabel())
                    .description(category.getDescription())
                    .count(category.getCount())
                    .bytes(category.getBytes())
                    .cleanable(category.isCleanable())
                    .samples(category.getSamples() == null ? new ArrayList<>() : category.getSamples())
                    .build());
        }
        return MaintenanceScanResultDTO.builder()
                .categories(categories)
                .totalBytes(result.getTotalBytes())
                .totalCount(result.getTotalCount())
                .build();
    }

    /**
     * 清理结果 → DTO。
     *
     * @param result 领域结果
     * @return DTO；null 入参返回 null
     */
    public MaintenanceCleanResultDTO toCleanResultDTO(MaintenanceCleanResult result) {
        if (result == null) {
            return null;
        }
        return MaintenanceCleanResultDTO.builder()
                .removedCount(result.getRemovedCount())
                .freedBytes(result.getFreedBytes())
                .cleanedCategories(result.getCleanedCategories())
                .failures(result.getFailures())
                .build();
    }
}
