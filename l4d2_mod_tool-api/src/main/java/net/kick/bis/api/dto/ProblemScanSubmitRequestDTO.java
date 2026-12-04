package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“提交问题 Mod 排查结果”的请求体，对应 POST /api/v1/tools/problem-scan/submit。
 * 使用方：trigger 层 ProblemScanController#submit，结果交给 ProblemScanService#submit 推进下一轮二分。
 */

import lombok.Data;
import net.kick.bis.types.enums.ProblemScanSubmitResultEnum;

import java.io.Serializable;

/**
 * 问题 Mod 排查的提交请求，用于告知当前轮次是否仍有问题。
 */
@Data
public class ProblemScanSubmitRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** still_exists = 仍有问题；gone = 已恢复正常 */
    private ProblemScanSubmitResultEnum result;
}
