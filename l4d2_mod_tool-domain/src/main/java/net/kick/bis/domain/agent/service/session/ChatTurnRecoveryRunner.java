package net.kick.bis.domain.agent.service.session;

/*
 * 文件职责：启动补偿器——应用启动时把 ai_chat_turn 中残留的 streaming 轮次统一标记为 failed。
 * 所属领域：agent / service.session。
 * 关键依赖：IAiChatTurnRepository、Spring Boot ApplicationRunner。
 * 被谁调用：Spring Boot 启动流程（ApplicationRunner）；@Order(1) 保证在 DatabaseInitializer(@Order(0)) 建表之后执行。
 * 数据来源/去向：只更新 ai_chat_turn 表，不产生外部 IO。
 * 结构说明：应用启动时本进程不可能有真实进行中的生成，残留 streaming 必为上次进程被强杀/崩溃遗留。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.adapter.repository.IAiChatTurnRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 崩溃残留轮次补偿器：服务启动时清理上次进程遗留的 streaming 轮次投影。
 *
 * <p>内存会话锁 activeSessions 在进程重启后天然为空，这里只负责把数据库里的轮次状态收口，
 * 避免前端历史记录一直显示“生成中”。
 *
 * <p>补偿失败只记录日志不阻断启动：历史投影异常不应阻止工具主功能启动。
 */
@Slf4j
@Component
@Order(1)
public class ChatTurnRecoveryRunner implements ApplicationRunner {

    /** 重启补偿写入的失败原因 */
    static final String STALE_ERROR_MESSAGE = "服务异常中断，上一轮生成未完成";

    @Autowired
    private IAiChatTurnRepository aiChatTurnRepository;

    @Override
    public void run(ApplicationArguments args) {
        try {
            int recovered = aiChatTurnRepository.failStaleStreamingTurns(STALE_ERROR_MESSAGE);
            if (recovered > 0) {
                log.warn("启动补偿：已将 {} 条残留 streaming 轮次标记为 failed", recovered);
            }
        } catch (Exception e) {
            log.error("启动补偿残留 streaming 轮次失败", e);
        }
    }
}