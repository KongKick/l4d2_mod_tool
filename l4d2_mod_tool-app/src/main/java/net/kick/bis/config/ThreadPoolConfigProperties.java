package net.kick.bis.config;

/*
 * 层次：应用启动层（l4d2_mod_tool-app）—— 配置属性类。
 * 职责：绑定 thread.pool.executor.config 前缀下的线程池参数，供 ThreadPoolConfig 构建线程池。
 * 使用方：ThreadPoolConfig#threadPoolExecutor（由 @EnableConfigurationProperties 注册为 Bean）。
 * 生效条件：ignoreInvalidFields=true，类型不匹配的配置项会被忽略而不是启动失败；未配置的项使用字段默认值。
 */

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 线程池配置属性，映射 thread.pool.executor.config 下的核心数、队列与拒绝策略。
 */
@Data
@ConfigurationProperties(prefix = "thread.pool.executor.config", ignoreInvalidFields = true)
public class ThreadPoolConfigProperties {

    /** 核心线程数，默认 20；单位：个，必须 > 0 */
    private Integer corePoolSize = 20;
    /** 最大线程数，默认 200；单位：个，必须 ≥ corePoolSize，否则 ThreadPoolExecutor 构造抛 IllegalArgumentException */
    private Integer maxPoolSize = 200;
    /** 最大等待时间，默认 10；单位：秒（ThreadPoolConfig 以 TimeUnit.SECONDS 传入），仅对超出核心数的空闲线程生效 */
    private Long keepAliveTime = 10L;
    /** 最大队列数，默认 5000；单位：个，即 LinkedBlockingQueue 容量，必须 > 0 */
    private Integer blockQueueSize = 5000;
    /*
     * AbortPolicy：丢弃任务并抛出RejectedExecutionException异常。
     * DiscardPolicy：直接丢弃任务，但是不会抛出异常
     * DiscardOldestPolicy：将最早进入队列的任务删除，之后再尝试加入队列的任务被拒绝
     * CallerRunsPolicy：如果任务添加线程池失败，那么主线程自己执行该任务
     * */
    /** 拒绝策略名称，默认 AbortPolicy；仅识别 AbortPolicy / DiscardPolicy / DiscardOldestPolicy / CallerRunsPolicy，其他值按 AbortPolicy 处理 */
    private String policy = "AbortPolicy";

}
