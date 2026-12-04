package net.kick.bis.infrastructure.dao.po;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Mod 文件身份表（mod_identity）的持久化对象。
 *
 * <p>记录文件系统身份（fileKey）与当前文件名的映射。文件名被外部修改后，
 * fileKey 不变，据此可把标签、隐藏状态与加载顺序迁到新文件名。
 * file_key 为 null 时退回「大小 + 创建时间 + 修改时间」合成键（见 identity_key）。
 *
 * <p>表使用自增主键：同一身份键可能对应多个文件（大小/时间完全相同的分段包），
 * 因此 identityKey 不能承担主键职责。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModIdentityPO {

    /** 身份键：k:fileKey 或 f:size:creationTime:lastModified（可能重复，不能作主键） */
    private String identityKey;

    /** 文件系统 fileKey；不支持时为空 */
    private String fileKey;

    /** 上次扫描到的文件名（保留原始大小写） */
    private String fileName;

    /** 上次扫描到的绝对路径 */
    private String filePath;

    /** 上次扫描到的字节数 */
    private Long sizeBytes;

    /** 上次扫描到的最后修改时间，epoch 毫秒 */
    private Long lastModified;

    /** 文件创建时间，epoch 毫秒；改名与同卷移动保持不变 */
    private Long creationTime;

    /** 创建时间：由 repository 显式传入 */
    private LocalDateTime createTime;

    /** 最后更新时间：由 repository 显式传入 */
    private LocalDateTime updateTime;
}
