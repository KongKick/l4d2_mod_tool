package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“解析崩溃转储”接口的请求体，对应 POST /api/v1/tools/minidump/parse。
 * 使用方：trigger 层 MinidumpController#parse，路径交给 domain.minidump.service.MinidumpService#parse 读取。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * Minidump 解析请求，指定待解析的崩溃转储文件路径。
 */
@Data
public class MinidumpParseRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** .mdmp / .dmp 文件绝对路径，必填；文件不存在或不可读时接口返回参数错误/读取失败 */
    private String path;
}
