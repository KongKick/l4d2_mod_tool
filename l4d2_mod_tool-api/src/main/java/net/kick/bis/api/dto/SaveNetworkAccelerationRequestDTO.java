package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：保存网络加速设置的请求体，对应 POST /api/v1/network/acceleration。
 * 使用方：trigger 层 NetworkAccelerationController 与前端设置页。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存网络加速设置请求。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveNetworkAccelerationRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 是否开启优选 IP 加速；为空表示沿用当前值 */
    private Boolean enabled;

    /** 加速模式：auto / manual */
    private String mode;

    /** 手动模式固定 IP；空表示未指定 */
    private String fixedIp;
}
