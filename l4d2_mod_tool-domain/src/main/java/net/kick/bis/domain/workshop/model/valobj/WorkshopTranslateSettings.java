package net.kick.bis.domain.workshop.model.valobj;

/*
 * 文件职责：工坊翻译的运行时设置，聚合翻译开关、服务商、语言与自定义 AI 凭据。
 * 所属层：领域模型层（domain.workshop.model.valobj）。
 * 关键依赖：WorkshopTranslateProviderEnum / WorkshopTranslateLanguageEnum。
 * 数据流：WorkshopTranslationService 从 IConfigStore 读取 Config 后组装，传给具体 Provider。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.WorkshopTranslateLanguageEnum;
import net.kick.bis.types.enums.WorkshopTranslateProviderEnum;

/**
 * 工坊翻译设置（运行时值对象）。
 *
 * <p>不可变语义：由服务每次从配置新建，调用方只读；字段名不是磁盘契约，磁盘键见 IConfigStore。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopTranslateSettings {

    /** 是否开启工坊详情自动翻译 */
    private boolean enabled;

    /** 翻译服务商 */
    private WorkshopTranslateProviderEnum provider;

    /** 源语言；AUTO 表示由服务商自动检测 */
    private WorkshopTranslateLanguageEnum sourceLang;

    /** 目标语言；不能为 AUTO */
    private WorkshopTranslateLanguageEnum targetLang;

    /** 自定义 AI 的 OpenAI 兼容 Base URL */
    private String customBaseUrl;

    /** 自定义 AI 的 API Key；仅在本地内存中使用，不写日志 */
    private String customApiKey;

    /** 自定义 AI 的模型 ID */
    private String customModelId;
}
