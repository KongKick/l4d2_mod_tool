package net.kick.bis.domain.agent.service.armory.plugins;

/*
 * 文件职责：ADK 日志插件——直接复用框架内置的 LoggingPlugin。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK 的 com.google.adk.plugins.LoggingPlugin。
 * 被谁调用：RunnerNode 按配置 runner.plugin-nameList（如 myLogPlugin）从容器取 Bean 挂到 InMemoryRunner。
 * 数据来源/去向：不产生数据，仅输出运行日志。
 * 结构说明：无状态 Spring 单例。
 */

import com.google.adk.plugins.LoggingPlugin;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * ADK 日志插件：继承内置 LoggingPlugin，记录智能体运行日志
 *
 * <p>职责边界：空实现，行为完全继承父类。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：取决于父类；本类无自有状态。
 * <p>可变状态：无。
 */
@Slf4j
@Service
public class MyLogPlugin extends LoggingPlugin {
}
