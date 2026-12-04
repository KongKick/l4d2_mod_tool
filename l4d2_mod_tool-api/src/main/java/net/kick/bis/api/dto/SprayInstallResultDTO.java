package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“喷漆安装”接口的响应数据，对应 POST /api/v1/tools/spray/install 的 Response.data。
 * 使用方：trigger 层 SprayController#install（由 SprayService#install 返回）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 喷漆安装结果，返回打包后的 VPK 名称、路径与文件统计。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SprayInstallResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 安装到 addons 的 VPK 名（不含 .vpk 扩展名）；已做非法字符清洗，请求未指定 packageName 时沿用贴图名 */
    private String packageName;
    /** 生成的 .vpk 文件绝对路径（位于 addons 根目录） */
    private String outputPath;
    /** 打包的源文件总数（临时目录内的 .vtf + .vmt），单位：个，通常为 2 */
    private int totalFiles;
    /** 实际写入 VPK 的文件数，单位：个；取自 VpkToolService#pack 的打包统计 */
    private int packedFiles;
}
