package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：设置页网络加速卡片需要的状态快照，对应 GET /api/v1/network/acceleration。
 * 使用方：trigger 层 NetworkAccelerationController 与前端 SettingsCard。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 网络加速状态响应。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkAccelerationStatusDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 总开关是否开启 */
    private boolean enabled;

    /** 加速模式：auto / manual */
    private String mode;

    /** 手动模式持久化的固定 IP */
    private String fixedIp;

    /** 当前实际使用的 IP */
    private String currentIp;

    /** 当前 IP 分类，例如「steam官方-新加坡」 */
    private String currentCategory;

    /** 是否正在后台测速 */
    private boolean selecting;

    /** 最近一次优选失败原因 */
    private String lastError;

    /** 候选 IP 列表 */
    private List<NetworkIpOptionDTO> candidates;
}
