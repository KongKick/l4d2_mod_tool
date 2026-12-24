package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：智能体会话事件领域记录——对应 ai_chat_event 表的一行。
 * 所属领域：agent。
 * 关键依赖：无。
 * 数据来源/去向：ai_chat_event 表 ↔ 本对象；由基础设施层仓储实现转换。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 智能体会话事件记录。
 *
 * <p>eventJson 是 ADK Event.toJson() 的完整原始事件；eventType / contentText 是为查询与预览准备的投影列。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatEventRecord {

    /** 自增序号：事件排序依据 */
    private Long seq;

    /** ADK 事件 ID（event.id，唯一） */
    private String eventId;

    /** 所属会话 ID */
    private String sessionId;

    /** 所属 runAsync 调用 ID（同一次运行的事件同值） */
    private String invocationId;

    /** 事件作者：user / model / 子 Agent 名 */
    private String author;

    /** 事件类型：user_message / model_message / tool_call / tool_result / compaction / other */
    private String eventType;

    /** 抽取出的可读文本（预览、搜索用） */
    private String contentText;

    /** Event.toJson() 完整原始事件 */
    private String eventJson;

    /** ADK 事件时间戳，epoch 毫秒 */
    private Long timestampMs;

    /** 入库时间 */
    private LocalDateTime createTime;
}