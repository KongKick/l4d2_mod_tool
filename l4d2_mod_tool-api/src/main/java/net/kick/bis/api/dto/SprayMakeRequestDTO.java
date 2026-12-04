package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载喷漆工具两个接口的请求体：POST /api/v1/tools/spray/export（导出）与 /api/v1/tools/spray/install（安装到 addons）。
 * 使用方：trigger 层 SprayController#export / #install，参数透传给 domain.spray.service.SprayService。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * 喷漆导出/安装请求
 */
@Data
public class SprayMakeRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    // TODO(重构): SprayMakeRequestDTO 同时服务 /export 与 /install 两个接口，targetDir 与 packageName 按场景互斥却无任何校验，建议拆分为 SprayExportRequestDTO / SprayInstallRequestDTO。

    /** 源图片绝对路径，必填；支持常见位图格式，服务端会缩放为 size×size 正方形 */
    private String sourcePath;
    /** 输出尺寸（正方形），常用 128/256/512 */
    private int size = 256;
    /** 贴图名（不含扩展名） */
    private String name = "spray";
    /** 导出目录（导出时必填） */
    private String targetDir;
    /** 安装到 addons 时的 VPK 名（不含扩展名） */
    private String packageName;
}
