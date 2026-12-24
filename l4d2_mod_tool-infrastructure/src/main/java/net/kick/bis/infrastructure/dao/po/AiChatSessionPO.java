package net.kick.bis.infrastructure.dao.po;

/*
 * 文件职责：ai_chat_session（智能体会话表）的持久化对象。
 * 所属层：infrastructure / dao.po。
 * 数据流：会话仓储 ↔ 本 PO ↔ ai_chat_session 表。
 * 结构说明：create_time / update_time / deleted 复用 BasePO，与其它表保持同一套审计列约定。
 */

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * 智能体会话表（ai_chat_session）的持久化对象。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_chat_session")
public class AiChatSessionPO extends BasePO {

    /** 会话 ID（UUID，对应 ADK sessionId） */
    @TableId(value = "session_id", type = IdType.INPUT)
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
}