package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：保存「工坊数据」两个开关，对应 POST /api/v1/toolConfig/workshopData。
 * 使用方：trigger 层 ToolConfigController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存工坊数据设置请求。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveWorkshopDataRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 是否开启工坊信息存储 */
    private Boolean metaEnabled;

    /** 是否开启 Mod 更新检测；必须同时开启工坊信息存储 */
    private Boolean updateCheckEnabled;
}
