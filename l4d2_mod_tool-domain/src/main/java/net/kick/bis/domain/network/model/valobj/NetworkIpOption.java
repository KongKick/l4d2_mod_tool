package net.kick.bis.domain.network.model.valobj;

/*
 * 文件职责：Steam CDN 优选 IP 的候选节点，承载 IP、分类与一次测速结果。
 * 所属领域：network（Steam CDN 网络加速）。
 * 关键依赖：无。
 * 数据流：IP 池 / 内置兜底 → 延迟探测 → 下载测速 → 选中结果；同时作为设置页候选列表返回。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个 Steam CDN 候选 IP。
 *
 * <p>生命周期：单次优选流程内创建，选中后会作为当前 IP 缓存到应用重启；
 * 延迟与速度字段只在最近一次测速后有效，手动指定时可为空。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NetworkIpOption {

    /** IPv4 或 IPv6 字面量，不包含端口 */
    private String ip;

    /** IP 池返回的分类，例如「steam官方-新加坡」；手动指定时为「手动指定」 */
    private String category;

    /** TCP 80 端口握手延迟，单位毫秒；未测或不可达时为空 */
    private Integer latencyMs;

    /** 512KB 下载测速结果，单位字节/秒；未测或失败时为空 */
    private Long speedBytesPerSec;
}
