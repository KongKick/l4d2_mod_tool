package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：智能体会话领域记录——对应 ai_chat_session 表的一行。
 * 所属领域：agent。
 * 关键依赖：无。
 * 数据来源/去向：ai_chat_session 表 ↔ 本对象；由基础设施层仓储实现转换。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 智能体会话记录。
 *
 * <p>stateJson 是 ADK Session.state 的 JSON 快照（含工作流 outputKey）；version 是乐观锁版本号。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatSessionRecord {

    /** 会话 ID（UUID，对应 ADK sessionId） */
    private String sessionId;

    /** 所属智能体 ID */
    private String agentId;

    /** ADK 应用名（装配时的 app-name） */
    private String appName;

    /** 用户标识（桌面端固定值） */
    private String userId;

    /** 会话标题 */
    private String title;

    /** ADK Session.state 的 JSON 快照（含工作流 outputKey） */
    private String stateJson;

    /** 乐观锁版本号 */
    private Integer version;

    /** 已持久化事件数 */
    private Integer eventCount;

    /** 最后消息时间，epoch 毫秒（会话列表排序用） */
    private Long lastMessageAt;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}