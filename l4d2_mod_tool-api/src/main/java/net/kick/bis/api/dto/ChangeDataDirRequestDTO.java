package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：数据目录切换请求，作为 POST /api/v1/dataDir/change 的请求体。
 * 使用方：trigger 层 DataDirController；只登记请求，实际迁移在下次启动时执行。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 切换数据目录请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChangeDataDirRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标目录绝对路径；留空表示恢复默认目录 */
    private String path;
}
