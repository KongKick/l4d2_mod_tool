package net.kick.bis.config;

/*
 * 层次：应用启动层（l4d2_mod_tool-app）—— 配置类。
 * 职责：按 thread.pool.executor.config 配置构建全局 ThreadPoolExecutor Bean，并开启 @Async 支持。
 * 使用方：Spring 容器（@EnableAsync 后异步方法默认使用该线程池）；业务代码也可按类型注入 ThreadPoolExecutor。
 * 生效条件：容器中不存在其他 ThreadPoolExecutor Bean 时才创建（@ConditionalOnMissingBean）。
 */

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.concurrent.*;

/**
 * 线程池配置，按配置项构建全局共用的 ThreadPoolExecutor 并开启异步支持。
 * <p>
 * 默认参数（见 {@link ThreadPoolConfigProperties}）：核心 20、最大 200、空闲 10 秒、队列 5000、AbortPolicy。
 */
@Slf4j
@EnableAsync
@Configuration
@EnableConfigurationProperties(ThreadPoolConfigProperties.class)
public class ThreadPoolConfig {

    /**
     * 构建全局线程池。
     * <p>
     * 拒绝策略按配置字符串匹配（AbortPolicy / DiscardPolicy / DiscardOldestPolicy / CallerRunsPolicy），
     * 其他取值一律回退为 AbortPolicy。队列为有界 LinkedBlockingQueue（容量来自配置），
     * 因此最大线程数只有在队列满后才会被使用。
     *
     * @param properties 线程池配置属性
     * @return 全局共用的线程池
     * @throws ClassNotFoundException    未使用
     * @throws InstantiationException    未使用
     * @throws IllegalAccessException    未使用
     */
    @Bean
    @ConditionalOnMissingBean(ThreadPoolExecutor.class)
    public ThreadPoolExecutor threadPoolExecutor(ThreadPoolConfigProperties properties) throws ClassNotFoundException, InstantiationException, IllegalAccessException {
        // 实例化策略
        RejectedExecutionHandler handler;
        switch (properties.getPolicy()){
            case "AbortPolicy":
                handler = new ThreadPoolExecutor.AbortPolicy();
                break;
            case "DiscardPolicy":
                handler = new ThreadPoolExecutor.DiscardPolicy();
                break;
            case "DiscardOldestPolicy":
                handler = new ThreadPoolExecutor.DiscardOldestPolicy();
                break;
            case "CallerRunsPolicy":
                handler = new ThreadPoolExecutor.CallerRunsPolicy();
                break;
            default:
                handler = new ThreadPoolExecutor.AbortPolicy();
                break;
        }
        // 创建线程池
        return new ThreadPoolExecutor(properties.getCorePoolSize(),
                properties.getMaxPoolSize(),
                properties.getKeepAliveTime(),
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(properties.getBlockQueueSize()),
                Executors.defaultThreadFactory(),
                handler);
    }

}
