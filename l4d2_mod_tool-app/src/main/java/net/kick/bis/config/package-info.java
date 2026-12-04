/**
 * 1. 用于管理引入的Jar所需的资源启动或者初始化处理
 * 2. 如果有AOP切面，可以再建一个aop包，来写切面逻辑
 *
 * 层次：应用启动层（l4d2_mod_tool-app）—— 全局配置包。
 * 内容：AiAgentAutoConfig（智能体装配）、GuavaConfig（缓存 Bean）、NativeHintsConfig（Native 反射提示）、
 *      WebMvcConfig（全局 CORS）、ThreadPoolConfig 及其配置属性、
 *      MybatisPlusConfig（MyBatis-Plus 类型处理器注册）等全局 @Configuration 类。
 *      MyBatis 运行时组件（TypeHandler、MetaObjectHandler）在 infrastructure.dao.handler。
 * 使用方：Spring Boot 容器在启动期加载，业务代码按 @Bean 名称注入。
 */
package net.kick.bis.config;
