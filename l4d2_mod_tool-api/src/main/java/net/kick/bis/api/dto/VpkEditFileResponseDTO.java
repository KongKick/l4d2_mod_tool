package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：写入编辑工作区后的文件状态。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 编辑工作区文件状态 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkEditFileResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目路径 */
    private String path;
    /** 工作区内容大小 */
    private Long sizeBytes;
    /** 会话内脏文件数 */
    private Integer dirtyCount;
}