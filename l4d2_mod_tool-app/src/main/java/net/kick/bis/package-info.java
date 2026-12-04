/**
 * 应用启动层，注意Application所在的包路径，是在上一层。这样才能扫描到其他 module
 *
 * 层次：应用启动层（l4d2_mod_tool-app）。
 * 内容：Application 启动类、config 配置包。
 * 依赖：通过 pom 依赖 trigger / infrastructure，由 Spring Boot 统一装配其余模块。
 * 使用方：无（最终可执行 jar 的入口）。
 * */
package net.kick.bis;
