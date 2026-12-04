package net.kick.bis.domain.mod.service;

import net.kick.bis.domain.mod.model.valobj.ModDetail;

/**
 * 单个 Mod 详情查询。
 *
 * <p>文件职责：按文件名在 addons 根目录 / disabled / workshop 三处定位 VPK，
 * 返回列表已有字段 + 预览图 + 地图战役/章节。
 * <p>所属领域：mod（Mod 管理）。
 */
public interface IModDetailService {

    /**
     * 读取单个 Mod 的详情。
     *
     * @param addonDir addons 目录绝对路径
     * @param fileName VPK 文件名（仅 base name，不允许路径分隔符）
     * @return 文件基础信息、VPK 解析字段、预览图与地图章节
     * @throws IllegalArgumentException 目录无效、文件名非法或三个位置都找不到该文件
     * 副作用：只读磁盘（打开 VPK 读取目录树、addoninfo、预览图与 mission 文件），不写文件。
     */
    ModDetail detail(String addonDir, String fileName);
}
