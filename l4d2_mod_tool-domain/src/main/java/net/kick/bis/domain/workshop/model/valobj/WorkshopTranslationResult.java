package net.kick.bis.domain.workshop.model.valobj;

/*
 * 文件职责：单次工坊翻译的结果，包含译后文本、是否实际翻译以及失败原因。
 * 所属层：领域模型层（domain.workshop.model.valobj）。
 * 关键依赖：无。
 * 数据流：WorkshopTranslationService → trigger 层 DTO → 前端；失败时 text 保持原文。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工坊翻译结果。
 *
 * <p>失败不抛异常：调用方（工坊详情）需要在任何情况下展示内容，因此用 translated=false
 * 表示“保留原文”，error 仅用于界面提示与日志，不参与内容渲染。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopTranslationResult {

    /** 最终展示文本：成功时为译文，失败时与原文一致 */
    private String text;

    /** 是否真正产生了不同的译文；false 表示保留原文 */
    private boolean translated;

    /** 实际使用的服务商值 */
    private String provider;

    /** 源语言配置值；自动检测时仍为 auto */
    private String sourceLang;

    /** 目标语言配置值 */
    private String targetLang;

    /** 失败原因；成功或“已是目标语言”时为 null */
    private String error;
}
