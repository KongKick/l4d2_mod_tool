package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊标题/描述翻译领域服务契约。
 * 所属层：领域服务层（domain.workshop.service）。
 * 关键依赖：WorkshopTranslationResult。
 * 数据流：trigger 层 WorkshopController → 本接口 → 具体翻译服务。
 */

import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslationResult;

/**
 * 工坊翻译服务。
 *
 * <p>实现必须保证：翻译失败时返回原文而不是抛异常，调用方无需额外兜底。
 */
public interface IWorkshopTranslationService {

    /**
     * 按当前配置翻译一段文本。
     *
     * @param text 待翻译文本，可为 null/空白
     * @return 翻译结果；失败时 text 为原文，translated=false，error 说明原因
     * 副作用：可能向第三方翻译服务发起 HTTP 请求，并写入进程内缓存
     */
    WorkshopTranslationResult translate(String text);
}
