package net.kick.bis.domain.update.model.valobj;

/*
 * 文件职责：安装包下载源（GitCode / GitHub 直链或 ghproxy 前缀）及其测速结果。
 * 所属领域：update。
 * 数据流：UpdateService 根据当前检查结果生成源列表 → 延迟探测 → trigger 层 Converter 转 DTO → 前端下拉框展示。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 一个安装包下载源。
 *
 * <p>生命周期：每次读取列表时新建；延迟探测会生成带 {@code latencyMs} 的新实例，
 * 不修改旧实例，方便前端并发刷新时整体替换。
 *
 * <p>持有的可变状态：无。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateMirror implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 下载源展示名，如「GitCode 国内」「GitHub 直连」「ghfast 镜像」 */
    private String label;

    /**
     * 下载地址：
     * <ul>
     *   <li>{@code direct=true}：完整安装包地址；</li>
     *   <li>{@code direct=false}：镜像前缀，由后端拼到 GitHub 安装包地址前。</li>
     * </ul>
     */
    private String url;

    /** true 表示 url 是完整安装包地址；false 表示 url 是镜像前缀 */
    private boolean direct;

    /** 延迟毫秒数；0 表示尚未测速，-1 表示超时或不可用 */
    private long latencyMs;
}
