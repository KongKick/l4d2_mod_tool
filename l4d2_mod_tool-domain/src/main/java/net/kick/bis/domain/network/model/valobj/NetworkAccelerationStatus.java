package net.kick.bis.domain.network.model.valobj;

/*
 * 文件职责：网络加速设置页需要的完整状态快照，包含开关、模式、当前 IP、候选列表与测速状态。
 * 所属领域：network（Steam CDN 网络加速）。
 * 关键依赖：NetworkAccelerationModeEnum、NetworkIpOption。
 * 数据流：NetworkAccelerationService 内存状态 → trigger 层 DTO → 设置页轮询展示。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.NetworkAccelerationModeEnum;

import java.util.List;

/**
 * 网络加速状态快照。
 *
 * <p>由服务层在读取时新建，调用方修改不会影响内部状态；candidates 为不可变列表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkAccelerationStatus {

    /** 总开关是否开启 */
    private boolean enabled;

    /** 当前加速模式 */
    private NetworkAccelerationModeEnum mode;

    /** 手动模式持久化的固定 IP；自动模式可能为空 */
    private String fixedIp;

    /** 当前实际使用的 IP；未开启、尚未优选或手动模式未配置时为空 */
    private String currentIp;

    /** 当前 IP 的分类，例如「steam官方-新加坡」或「手动指定」 */
    private String currentCategory;

    /** 是否正在后台测速优选 */
    private boolean selecting;

    /** 最近一次优选失败的原因；成功时为空 */
    private String lastError;

    /** 候选 IP 列表；测速后按延迟从低到高排列 */
    private List<NetworkIpOption> candidates;
}
