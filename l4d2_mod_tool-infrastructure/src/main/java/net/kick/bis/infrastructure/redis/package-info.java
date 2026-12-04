/**
 * 层次：基础设施层（l4d2_mod_tool-infrastructure）—— Redis 配置包。
 * 职责：提供 Redis 连接/序列化配置及缓存访问实现。
 * 现状：仅有 package-info，没有 Redis 配置类；pom 也未引入 spring-boot-starter-data-redis，
 *      项目内的缓存/状态都放在本地文件或内存字段中。
 */
package net.kick.bis.infrastructure.redis;
