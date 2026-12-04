package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“VPK 解包”接口的请求体，对应 POST /api/v1/tools/vpk/unpack。
 * 使用方：trigger 层 VpkToolController#unpack，参数透传给 domain.vpk.service.VpkService#unpack。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * VPK 解包请求
 */
@Data
public class VpkUnpackRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待解包的 .vpk 文件绝对路径，必填；仅处理单文件 VPK，条目指向外部归档（xxx_001.vpk）时会被跳过并计数 */
    private String vpkPath;
    /** 解包目标根目录，必填且必须已存在；服务端会在其下新建“VPK 同名文件夹”，目录层级展开到该文件夹内 */
    private String targetRoot;
}
