package net.kick.bis.domain.workshop.adapter.port;

/*
 * 文件职责：工坊翻译服务商的策略端口，屏蔽 Microsoft / Yandex / 自定义 AI 的协议差异。
 * 所属层：领域端口层（domain.workshop.adapter.port）。
 * 关键依赖：WorkshopTranslateSettings / WorkshopTranslateProviderEnum。
 * 数据流：WorkshopTranslateProviderFactory → 具体 Provider → 第三方翻译接口。
 */

import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslateSettings;
import net.kick.bis.types.enums.WorkshopTranslateProviderEnum;

/**
 * 工坊翻译服务商。
 *
 * <p>实现类由 Spring 注册为 {@code @Component}，工厂按 {@link #provider()} 建索引。
 * 线程安全：实现类应无状态；HTTP 客户端可复用。
 */
public interface IWorkshopTranslateProvider {

    /**
     * 当前实现对应的服务商枚举。
     *
     * @return 服务商枚举，不能为 null
     */
    WorkshopTranslateProviderEnum provider();

    /**
     * 翻译一段文本。
     *
     * @param text     待翻译文本，已由服务层去除首尾空白且非空
     * @param settings 当前翻译设置，包含源/目标语言与自定义 AI 凭据
     * @return 译文；不能为空
     * @throws Exception 上游失败、配置缺失或响应无法解析
     * 副作用：向第三方翻译服务发起 HTTP 请求
     */
    String translate(String text, WorkshopTranslateSettings settings) throws Exception;
}
