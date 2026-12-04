package net.kick.bis.infrastructure.dao.po;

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
 * Mod 元数据缓存表（mod_meta）的持久化对象。
 *
 * <p>缓存 VPK 解析结果（标题/作者/版本/描述/标签/文件数）与文件绝对路径，
 * 避免列表接口反复打开 VPK；路径随启停移动更新，可直接用于定位文件。
 * 以 fileName + sizeBytes + lastModified 三者共同判断解析缓存是否仍有效：任一变化即视为需要重新解析。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("mod_meta")
public class ModMetaPO {

    /** 主键：VPK 文件名（小写，含扩展名） */
    @TableId(value = "file_name", type = IdType.INPUT)
    private String fileName;

    /** VPK 文件当前绝对路径（随启停移动刷新），便于直接定位文件 */
    private String filePath;

    /** 解析时文件的字节数，用于判断缓存是否过期 */
    private Long sizeBytes;

    /** 解析时文件的最后修改时间（epoch 毫秒），用于判断缓存是否过期 */
    private Long lastModified;

    /** VPK 格式版本（1/2） */
    private Integer vpkVersion;

    /** VPK 内部文件条目数，解析失败为 -1 */
    private Integer fileCount;

    /** 一级标签 */
    private String primaryTag;

    /** 二级标签，JSON 数组字符串（仅用于展示，不参与查询） */
    private String secondaryTags;

    /** addoninfo.txt 中的 Mod 名称 */
    private String title;

    /** 作者 */
    private String author;

    /** 版本 */
    private String version;

    /** 描述 */
    private String description;

    /** 解析失败原因，成功时为 null */
    private String parseError;

    /**
     * 是否禁用：true 表示文件位于 addons/disabled，游戏不加载。
     *
     * <p>该值由磁盘位置推导后写入，属于「状态镜像」而非独立真相：
     * 每次扫描与启停都会用磁盘结果覆盖，避免与实际目录不一致。
     */
    private Boolean disabled;

    /** 创建时间：插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    /** 最后更新时间：插入/更新时自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 逻辑删除标记：false 未删除，true 已删除 */
    @TableLogic
    @Builder.Default
    private Boolean deleted = false;
}
