package net.kick.bis.domain.server.model.valobj;

/*
 * 文件职责：服务器配置批量导入的统计结果（值对象）。
 * 所属领域：server。
 * 关键依赖：无（纯数据）。
 * 数据来源/去向：由 ServerRegistryService#importServers 计算，经 trigger 层 Converter 转成 DTO 返回前端。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务器配置导入结果。
 *
 * <p>按「地址」去重：库里没有该地址算新增，有且名称/权重不同算更新，完全一致算跳过；
 * 地址非法或条目缺字段算失败，原因汇总在 {@link #messages}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerImportResult {

    /** 新增条数 */
    private int imported;
    /** 覆盖更新条数（同地址但名称或权重不同） */
    private int updated;
    /** 跳过条数（同地址且内容一致） */
    private int skipped;
    /** 失败条数（地址非法、缺字段等） */
    private int failed;

    /** 失败原因（中文），成功时为空列表 */
    @Builder.Default
    private List<String> messages = new ArrayList<>();
}
