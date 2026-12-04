/**
 * 层次：基础设施层（l4d2_mod_tool-infrastructure）—— 仓储实现包。
 * 职责：实现 domain 各领域 adapter.repository 中定义的 IXxxRepository 接口，内部通过 dao.mapper 访问数据库。
 * 现状：AppConfigRepositoryImpl、ServerRepositoryImpl、TagIndexRepositoryImpl；
 *      PO 与领域对象之间的转换集中在各实现类中，不扩散到 domain。
 */
package net.kick.bis.infrastructure.adapter.repository;
