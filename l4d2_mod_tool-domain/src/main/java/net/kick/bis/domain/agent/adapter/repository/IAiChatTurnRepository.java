package net.kick.bis.domain.agent.adapter.repository;

/*
 * 文件职责：对话轮次仓储端口——读写 ai_chat_turn 表。
 * 所属领域：agent。
 * 关键依赖：AiChatTurnRecord。
 * 被谁调用：ChatService（回合开始时 create、进入终态时 updateResult；会话历史查询 listBySessionId）。
 * 数据来源/去向：SQLite ai_chat_turn 表 ↔ AiChatTurnRecord；由 infrastructure 层实现。
 */

import net.kick.bis.domain.agent.model.valobj.AiChatTurnRecord;

import java.util.List;

/**
 * 智能体对话轮次仓储端口。
 */
public interface IAiChatTurnRepository {

    /**
     * 新增一条处于 streaming 状态的轮次投影。
     *
     * @param record 轮次记录（id、sessionId、userText、status、stateBeforeJson 必填）
     * 副作用：向 ai_chat_turn 表插入一行
     */
    void create(AiChatTurnRecord record);

    /**
     * 回填轮次的最终结果；只有 status 仍为 streaming 时才会更新。
     *
     * @param record 携带 id 与最终结果的记录
     * @return true 表示更新成功；false 表示轮次已被终结或不存在
     * 副作用：更新 ai_chat_turn 表一行
     */
    boolean updateResult(AiChatTurnRecord record);

    /**
     * 查询某会话的全部轮次，按创建时间升序。
     *
     * @param sessionId 会话 ID
     * @return 轮次列表；没有时返回空列表
     * 副作用：只读 ai_chat_turn 表
     */
    List<AiChatTurnRecord> listBySessionId(String sessionId);

    /**
     * 启动补偿：把所有遗留的 streaming 轮次标记为 failed（服务异常中断，生成未完成）。
     *
     * @param errorMessage 写入 error_message 的失败原因
     * @return 实际补偿的轮次数
     * 副作用：更新 ai_chat_turn 表残留的 streaming 行（status / error_message / finish_time / update_time）
     */
    int failStaleStreamingTurns(String errorMessage);
}