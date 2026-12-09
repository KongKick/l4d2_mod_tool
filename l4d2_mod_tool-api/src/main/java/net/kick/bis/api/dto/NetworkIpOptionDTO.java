package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：网络加速候选 IP 的展示数据，嵌套在 NetworkAccelerationStatusDTO 中。
 * 使用方：trigger 层 NetworkAccelerationController 与前端候选下拉框。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 候选 IP 响应项。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkIpOptionDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** IPv4 / IPv6 字面量 */
    private String ip;

    /** IP 池分类 */
    private String category;

    /** TCP 延迟（毫秒），未测时为空 */
    private Integer latencyMs;

    /** 下载测速（字节/秒），未测时为空 */
    private Long speedBytesPerSec;
}
