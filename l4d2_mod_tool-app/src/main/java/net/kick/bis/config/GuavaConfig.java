package net.kick.bis.config;

/*
 * 层次：应用启动层（l4d2_mod_tool-app）—— 配置类。
 * 职责：注册一个 Guava 本地缓存 Bean（Bean 名 "cache"），写入后 3 秒过期。
 * 使用方：设计上是给需要短期缓存的业务注入使用；当前代码库中没有任何类注入该 Bean（仅本类与 AOT 生成代码引用）。
 */

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * Guava 缓存配置，提供一个写入后 3 秒过期的字符串缓存 Bean。
 * 生效条件：无条件创建（依赖 pom 中的 guava）。
 */
@Configuration
public class GuavaConfig {

    /**
     * 创建全局字符串缓存：key/value 均为 String，写入 3 秒后过期，无容量上限与刷新策略。
     *
     * @return Guava Cache 实例，Bean 名称 "cache"
     */
    @Bean(name = "cache")
    public Cache<String, String> cache() {
        return CacheBuilder.newBuilder()
                .expireAfterWrite(3, TimeUnit.SECONDS)
                .build();
    }

}
