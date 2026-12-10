package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：保存工坊 DNS 模式与自定义 DNS 地址，对应 POST /api/v1/toolConfig/workshopDns。
 * 使用方：trigger 层 ToolConfigController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存工坊 DNS 请求。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveWorkshopDnsRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 模式：system / dnspod / alidns / custom */
    private String mode;

    /** 自定义 DNS 地址；仅 custom 模式必填 */
    private String customAddress;
}
