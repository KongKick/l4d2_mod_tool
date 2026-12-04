package net.kick.bis.config;

import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import net.kick.bis.infrastructure.dao.handler.SqliteLocalDateTimeTypeHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.LocalDateTime;

/**
 * MyBatis-Plus 配置：注册 SQLite 的 LocalDateTime 类型处理器。
 *
 * <p>SQLite JDBC 对 setObject(LocalDateTime) 支持不完整，统一改为 ISO-8601 文本读写；
 * 用代码显式注册，避免依赖 type-handlers-package 的包扫描在 native 下失效。
 */
@Configuration(proxyBeanMethods = false)
public class MybatisPlusConfig {

    @Bean
    public ConfigurationCustomizer sqliteLocalDateTimeTypeHandlerCustomizer() {
        return configuration -> configuration.getTypeHandlerRegistry()
                .register(LocalDateTime.class, new SqliteLocalDateTimeTypeHandler());
    }
}
