package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“VPK 打包”接口的响应数据，对应 POST /api/v1/tools/vpk/pack 的 Response.data。
 * 使用方：trigger 层 VpkToolController#pack（由 VpkToolService#pack 返回）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * VPK 打包结果，返回输出路径与打包文件数量。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkPackResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 打包源目录绝对路径（回显请求参数），便于前端展示 */
    private String sourceDir;
    /** 生成的 .vpk 文件绝对路径，必有值（成功时才返回本对象）；输出固定为 VPK v1 格式 */
    private String outputPath;
    /** 源目录下递归收集到的文件总数，单位：个；包含未写入条目的文件 */
    private int totalFiles;
    /** 实际写入 VPK 目录树的文件数，单位：个；≤ totalFiles */
    private int packedFiles;
}
