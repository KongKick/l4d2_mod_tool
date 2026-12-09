package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：保存工坊数据源选择，对应 POST /api/v1/toolConfig/workshopDataSource。
 * 使用方：trigger 层 ToolConfigController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存工坊数据源请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveWorkshopDataSourceRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 数据源值：laoyutang / zhrradiant */
    private String source;
}
