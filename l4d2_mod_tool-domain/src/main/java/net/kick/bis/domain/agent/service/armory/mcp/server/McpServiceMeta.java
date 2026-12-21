package net.kick.bis.domain.agent.service.armory.mcp.server;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 内置 MCP 服务展示元数据。
 *
 * <p>新增带 {@code @Tool} 方法的 {@code @Service} 时，在类上标注本注解即可自动向前端提供中文名称与主题摘要，
 * 无需修改前端代码；未标注时退回使用 Bean 名并省略摘要。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface McpServiceMeta {

    /** 展示名称（中文） */
    String name();

    /** 一句话主题摘要，用于卡片与悬浮提示精简展示 */
    String summary() default "";
}