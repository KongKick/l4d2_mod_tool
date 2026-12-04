/**
 * 层次：基础设施层（l4d2_mod_tool-infrastructure）—— 持久化对象包。
 * 职责：数据库表映射对象 XxxPO（与 Entity/Aggregate 区分），仅供 dao.mapper 与 adapter.repository 使用。
 * 现状：AppConfigPO、ModTagPO、ModTagSecondaryPO、ServerPO、RecentServerPO、
 *      ProblemScanSessionPO、ProblemScanItemPO、WorkshopTaskPO、DownloadTaskPO；
 *      统一包含 createTime / updateTime（LocalDateTime）与 deleted（Boolean，@TableLogic）审计字段。
 */
package net.kick.bis.infrastructure.dao.po;
