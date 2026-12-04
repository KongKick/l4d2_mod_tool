/**
 * 层次：基础设施层（l4d2_mod_tool-infrastructure）—— 数据库访问与初始化包。
 * 职责：DatabaseInitializer（建表、补列、旧列改名的数据搬迁、schema 版本）、旧 JSON 一次性迁移
 *      （ConfigJsonMigration / ServerJsonMigration / TagIndexJsonMigration / ProblemScanJsonMigration）；
 *      MyBatis TypeHandler 与公共字段填充（MybatisMetaObjectHandler）在 dao.handler，
 *      Mapper 在 dao.mapper，表映射对象在 dao.po；
 *      MyBatis-Plus 的 @Configuration（MybatisPlusConfig）放在 app 模块的 net.kick.bis.config。
 * 现状：SQLite + MyBatis-Plus，数据库文件位于数据目录下的 l4d2.db（默认 %LOCALAPPDATA%/l4d2-mod-tool）。
 * 注意：旧列迁移只针对 LEGACY_TIME_TABLES 中的 4 张表，业务字段 updated_at / created_at 不能被误删。
 */
package net.kick.bis.infrastructure.dao;
