package net.kick.bis.domain.download.service.locator;

/*
 * 文件职责：定位责任链的动态上下文，携带解析后的 addons 根目录供各节点复用。
 * 所属领域：download。
 * 关键依赖：无。
 * 数据来源/去向：由 DownloadFileLocator 在发起定位时创建，随链路向下传递。
 */

import java.nio.file.Path;

/**
 * 定位上下文。
 *
 * <p>责任链的第二个泛型参数：把「本次查询固定不变的基准目录」放在这里，
 * 避免每个节点重复解析路径。
 *
 * @param root addons 根目录绝对路径；saveDir 非法时为 null
 */
public record LocateContext(Path root) {
}
