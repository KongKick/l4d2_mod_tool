package net.kick.bis.domain.network.model.valobj;

/*
 * 文件职责：保存网络加速设置时使用的领域入参，避免服务层直接依赖 api 请求 DTO。
 * 所属领域：network（Steam CDN 网络加速）。
 * 关键依赖：NetworkAccelerationModeEnum。
 * 数据流：trigger 层 Controller → NetworkAccelerationService#save → IConfigStore。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.NetworkAccelerationModeEnum;

/**
 * 一次网络加速设置变更。
 *
 * <p>字段为 null 表示沿用当前值；fixedIp 传空串表示清除固定 IP。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkAccelerationSettings {

    /** 是否开启优选 IP 加速 */
    private Boolean enabled;

    /** 加速模式 */
    private NetworkAccelerationModeEnum mode;

    /** 手动模式使用的固定 IP；空表示未指定 */
    private String fixedIp;
}
