package net.kick.bis.infrastructure.dao.po;

/*
 * 文件职责：通用下载任务表（download_task）的持久化对象。
 * 所属层：infrastructure 持久化层。
 * 关键依赖：无。
 * 数据来源/去向：由 DownloadTaskRepositoryImpl 从 domain 的 DownloadRecord 映射而来；
 *                下载中的高频进度只写内存，仅在创建与状态跃迁时落库。
 */

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 通用下载任务持久化对象。
 *
 * <p>下载管理是公共模块，source 区分来源（workshop / direct / other），
 * 因此表内不出现工坊专属字段名。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("download_task")
public class DownloadTaskPO {

    /** 主键：任务 ID（时间戳-序号） */
    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    /** 来源类型：workshop / direct / other */
    private String source;

    /** 来源内标识：工坊物品 ID、资源 ID 等 */
    private String sourceId;

    /** 展示标题 */
    private String title;

    /** 下载直链 */
    private String fileUrl;

    /** 落盘文件名（含扩展名） */
    private String filename;

    /** 目标目录绝对路径 */
    private String saveDir;

    /** 完成后的绝对路径 */
    private String filePath;

    /** 下载完成时文件的最后修改时间，epoch 毫秒；用于改名后的指纹匹配 */
    private Long fileLastModified;

    /** 来源声明大小，未知为 0 */
    private Long expectedSize;

    /** 成功后需要清理的同目录通配符 */
    private String cleanupPattern;

    /** 状态：pending / downloading / completed / failed / cancelled */
    private String status;

    /** 进度 0-100 */
    private Integer progress;

    /** 文件总字节数 */
    private Long totalBytes;

    /** 已下载字节数 */
    private Long downloadedBytes;

    /** 实时速度，字节/秒 */
    private Long speedBytesPerSec;

    /** 失败原因 */
    private String error;

    /** 创建时间，epoch 毫秒（排序用） */
    private Long createdAtMillis;

    /** 创建时间（展示用字符串） */
    private String createdAt;

    /** 创建时间：插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 最后更新时间：插入/更新时自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 逻辑删除：false 未删除，true 已删除 */
    @TableLogic
    @Builder.Default
    private Boolean deleted = false;
}
