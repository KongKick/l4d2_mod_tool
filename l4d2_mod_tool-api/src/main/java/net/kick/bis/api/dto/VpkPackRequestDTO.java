package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“VPK 打包”接口的请求体，对应 POST /api/v1/tools/vpk/pack。
 * 使用方：trigger 层 VpkToolController#pack，参数透传给 domain.vpk.service.VpkService#pack。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * VPK 打包请求：sourceDir 为 VPK 根目录（materials/scripts 等的父目录），outputDir 为输出目录
 */
@Data
public class VpkPackRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** VPK 内容根目录绝对路径，必填；其下应为 materials/、scripts/、models/ 等 VPK 内顶层目录 */
    private String sourceDir;
    /** 输出目录绝对路径，必填；必须是已存在的目录（不存在返回参数错误），输出文件同名时服务端追加序号 */
    private String outputDir;
    /** 可选输出文件名（不含 .vpk），为空则用源目录名 */
    private String outputName;
}
