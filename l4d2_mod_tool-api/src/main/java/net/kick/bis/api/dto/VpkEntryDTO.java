package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 内部单个条目的路径、大小与外部卷标记。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** VPK 内部条目摘要 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkEntryDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** VPK 内部完整路径，/ 分隔 */
    private String path;
    /** 条目完整大小（preload + 数据段） */
    private Long sizeBytes;
    /** 是否位于外部卷（xxx_001.vpk） */
    private Boolean external;
}