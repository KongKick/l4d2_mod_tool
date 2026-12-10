package net.kick.bis;

import net.kick.bis.config.DataDirBootstrap;
import org.springframework.ai.model.openai.autoconfigure.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jooq.JooqAutoConfiguration;
import org.springframework.boot.autoconfigure.sql.init.SqlInitializationAutoConfiguration;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.io.IOException;

/*
 * 层次：应用启动层（l4d2_mod_tool-app）。
 * 职责：Spring Boot 启动入口：开启自动装配、扫描各模块 Bean，并排除本项目用不到的自动配置。
 * 使用方：Maven/打包产物的 main 入口；包路径位于 net.kick.bis 顶层，因此能扫描到 api/domain/infrastructure/trigger/types 各模块。
 */

/**
 * 应用启动入口，负责开启 Spring Boot 容器并排除未使用的自动装配。
 */
@MapperScan(basePackages = "net.kick.bis.infrastructure.dao.mapper", sqlSessionFactoryRef = "sqlSessionFactory")
@EnableScheduling
@SpringBootApplication(exclude = {
        // 未使用 jOOQ 与 Spring SQL 初始化（建表由 DatabaseInitializer 负责）；
        // 不排除时 AOT 会为 JooqDependsOnDatabaseInitializationDetector 生成反射配置，native 编译因缺 jOOQ 失败
        JooqAutoConfiguration.class,
        SqlInitializationAutoConfiguration.class,
        // 以下为 Spring AI OpenAI 自动装配：项目只使用 DashScope/其他模型，排除后避免缺 api-key 时启动失败
        OpenAiChatAutoConfiguration.class,
        OpenAiAudioSpeechAutoConfiguration.class,
        OpenAiAudioTranscriptionAutoConfiguration.class,
        OpenAiEmbeddingAutoConfiguration.class,
        OpenAiImageAutoConfiguration.class,
        OpenAiModerationAutoConfiguration.class
})
public class Application {

    /**
     * 启动 Spring Boot 应用；命令行参数未透传给 SpringApplication（如需 --server.port 覆盖需改为 run(Application.class, args)）。
     *
     * @param args 命令行参数（当前实现未使用）
     * @throws IOException 数据目录无法创建时
     */
    public static void main(String[] args) throws IOException {
        // 数据目录必须在容器启动前确定：数据源 URL 与日志路径都依赖它；
        // 这里同时处理便携模式检测与用户切换目录后的数据迁移
        DataDirBootstrap.prepare();
        SpringApplication.run(Application.class);
    }

}
