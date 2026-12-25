package net.kick.bis.test.agent;

/*
 * 文件职责：ChatTurnRecoveryRunner 启动补偿器的单元测试。
 * 所属层：app / test.agent。
 * 说明：验证启动时会调用仓储清理残留 streaming 轮次，且仓储异常不会阻断应用启动。
 */

import net.kick.bis.domain.agent.adapter.repository.IAiChatTurnRepository;
import net.kick.bis.domain.agent.service.session.ChatTurnRecoveryRunner;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 启动补偿器测试。
 */
class ChatTurnRecoveryRunnerTest {

    @Test
    void startupMarksStaleStreamingTurnsAsFailed() {
        IAiChatTurnRepository turnRepository = mock(IAiChatTurnRepository.class);
        when(turnRepository.failStaleStreamingTurns(anyString())).thenReturn(2);
        ChatTurnRecoveryRunner runner = new ChatTurnRecoveryRunner();
        ReflectionTestUtils.setField(runner, "aiChatTurnRepository", turnRepository);

        runner.run(null);

        verify(turnRepository).failStaleStreamingTurns(anyString());
    }

    @Test
    void startupSwallowsRecoveryErrors() {
        IAiChatTurnRepository turnRepository = mock(IAiChatTurnRepository.class);
        when(turnRepository.failStaleStreamingTurns(anyString())).thenThrow(new RuntimeException("db down"));
        ChatTurnRecoveryRunner runner = new ChatTurnRecoveryRunner();
        ReflectionTestUtils.setField(runner, "aiChatTurnRepository", turnRepository);

        assertDoesNotThrow(() -> runner.run(null));
    }
}