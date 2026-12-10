package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊 Mod 的本地 .meta 元数据读写端口（领域服务接口）。
 * 所属领域：workshop。
 * 关键依赖：WorkshopMeta（领域值对象）。
 * 数据流：下载完成 / 工坊文件转移 → 写入 VPK 同名 .meta；Mod 扫描与更新检测 → 读取 .meta。
 */

import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;
import net.kick.bis.types.enums.DownloadSourceEnum;

import java.nio.file.Path;

/**
 * 工坊 Mod 元数据服务。
 *
 * <p>`.meta` 是 VPK 的伴随文件，随 Mod 一起移动/导出；它只保存工坊侧信息，
 * 不替代 `mod_meta` 的 VPK 解析缓存。
 */
public interface IWorkshopMetaService {

    /**
     * 工坊信息存储是否开启。
     *
     * @return 开启返回 true；配置读取失败按关闭处理
     */
    boolean isMetaEnabled();

    /**
     * Mod 更新检测是否开启。
     *
     * @return 同时开启信息存储与更新检测时返回 true
     */
    boolean isUpdateCheckEnabled();

    /**
     * 读取 VPK 对应的 .meta。
     *
     * @param vpkPath VPK 绝对路径
     * @return 元数据；文件不存在、JSON 损坏或工坊 ID 为空时返回 null
     * 副作用：只读磁盘
     */
    WorkshopMeta read(Path vpkPath);

    /**
     * 判断 .meta 中的远端更新时间是否晚于本地下载时间。
     *
     * @param meta 工坊元数据
     * @return 两个时间均可解析且远端更晚时返回 true；调用方需自行判断更新检测开关
     */
    boolean isUpdateAvailable(WorkshopMeta meta);

    /**
     * 下载完成后异步写入 .meta。
     *
     * <p>只处理工坊来源；会先写一份最小元数据保证更新检测可用，再尝试补全详情。
     * 写失败只记录日志，不影响已经完成的下载任务。
     *
     * @param source        下载来源
     * @param workshopId    工坊 ID
     * @param fallbackTitle 任务标题，用于详情接口不可用时兜底
     * @param fileUrl       下载地址
     * @param vpkPath       落盘后的 VPK 绝对路径
     */
    void saveFromDownloadAsync(DownloadSourceEnum source, String workshopId, String fallbackTitle,
                               String fileUrl, Path vpkPath);

    /**
     * 用完整工坊详情补写 .meta（用于详情页打开时补全历史文件）。
     *
     * @param vpkPath    VPK 绝对路径
     * @param workshopId 工坊 ID
     * @param detail     工坊详情
     * @return 写入成功返回 true；未开启存储、参数非法或写盘失败返回 false
     * 副作用：写 VPK 同目录的同名 .meta
     */
    boolean saveFromDetail(Path vpkPath, String workshopId, WorkshopDetailView detail);

    /**
     * 更新 .meta 中的远端更新时间，保留标题、作者等字段。
     *
     * @param vpkPath     VPK 绝对路径
     * @param timeUpdated 远端更新时间，RFC3339
     * @return 写入成功返回 true；没有 .meta 或写盘失败返回 false
     * 副作用：写 .meta
     */
    boolean updateTimeUpdated(Path vpkPath, String timeUpdated);
}
