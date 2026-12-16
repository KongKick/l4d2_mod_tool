package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 编辑会话提交、重建并原子替换后的结果。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** VPK 保存结果 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkCommitResultResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 文件名 */
    private String fileName;
    /** 重建后文件总数 */
    private Integer fileCount;
    /** 本次覆盖的脏文件数 */
    private Integer dirtyCount;
    /** 重建后 VPK 大小 */
    private Long sizeBytes;
    /** 替换前备份路径 */
    private String backupPath;
}