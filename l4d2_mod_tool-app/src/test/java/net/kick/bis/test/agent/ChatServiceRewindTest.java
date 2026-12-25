package net.kick.bis.test.agent;

/*
 * 文件职责：ChatService 会话回滚、会话互斥与历史读取归属校验的单元测试。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、ReflectionTestUtils、ChatService 及其仓储端口 Mock。
 * 说明：使用 LinkedList 承载轮次列表，验证回滚代码不依赖 List 的随机访问特性（避免 O(n²)）。
 */

import net.kick.bis.domain.agent.adapter.repository.IAiChatEventRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiChatSessionRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiChatTurnRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatFileRestoreResult;
import net.kick.bis.domain.agent.model.valobj.AiChatRewindResult;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatTurnRecord;
import net.kick.bis.domain.agent.model.valobj.ChatRewindMode;
import net.kick.bis.domain.agent.service.chat.ChatService;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * ChatService 单元测试：重点覆盖 Step 3 回滚的截断语义、锁与乐观锁错误转换，以及列表归属校验。
 */
class ChatServiceRewindTest {

    private static final String SESSION_ID = "s1";
    private static final String USER_ID = "u1";

    private ChatService chatService;
    private IAiChatSessionRepository sessionRepository;
    private IAiChatEventRepository eventRepository;
    private IAiChatTurnRepository turnRepository;
    private ToolFileBackupService toolFileBackupService;

    @BeforeEach
    void setUp() {
        chatService = new ChatService();
        sessionRepository = mock(IAiChatSessionRepository.class);
        eventRepository = mock(IAiChatEventRepository.class);
        turnRepository = mock(IAiChatTurnRepository.class);
        toolFileBackupService = mock(ToolFileBackupService.class);
        ReflectionTestUtils.setField(chatService, "aiChatSessionRepository", sessionRepository);
        ReflectionTestUtils.setField(chatService, "aiChatEventRepository", eventRepository);
        ReflectionTestUtils.setField(chatService, "aiChatTurnRepository", turnRepository);
        ReflectionTestUtils.setField(chatService, "toolFileBackupService", toolFileBackupService);
    }

    @Test
    void editModeTruncatesTargetAndLaterTurnsOnLinkedList() {
        AiChatSessionRecord session = session(4, "{\"step\":2}", "旧问题");
        List<AiChatTurnRecord> turns = new LinkedList<>(List.of(
                turn("t1", 1, 2, "旧问题", "{}"),
                turn("t2", 3, 4, "第二个问题", "{\"step\":1}"),
                turn("t3", 5, 6, "第三个问题", "{\"step\":2}")
        ));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);
        stubRewind(4, 2);

        AiChatRewindResult result = chatService.rewindTurn(SESSION_ID, USER_ID, "t2", ChatRewindMode.EDIT);

        assertEquals("第二个问题", result.getUserText());
        verify(sessionRepository).rewind(SESSION_ID, 2, "{\"step\":1}", 4, List.of("t2", "t3"));
        verify(sessionRepository, never()).clearTitleIfMatches(anyString(), anyString());
    }

    @Test
    void regenerateFirstTurnDeletesAllTurnsAndClearsAutoTitle() {
        AiChatSessionRecord session = session(2, "{}", "旧问题");
        List<AiChatTurnRecord> turns = new LinkedList<>(List.of(
                turn("t1", 1, 2, "旧问题", "{}"),
                turn("t2", 3, 4, "第二个问题", "{\"step\":1}")
        ));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);
        stubRewind(4, 2);

        AiChatRewindResult result = chatService.rewindTurn(SESSION_ID, USER_ID, "t1", ChatRewindMode.REGENERATE);

        assertEquals("旧问题", result.getUserText());
        verify(sessionRepository).rewind(SESSION_ID, 0, "{}", 2, List.of("t1", "t2"));
        // 标题等于首轮自动生成标题时清空，下次发送会按新首条消息重新生成
        verify(sessionRepository).clearTitleIfMatches(SESSION_ID, "旧问题");
    }

    @Test
    void editFirstTurnKeepsManuallyRenamedTitle() {
        AiChatSessionRecord session = session(2, "{}", "用户手动改的标题");
        List<AiChatTurnRecord> turns = new LinkedList<>(List.of(
                turn("t1", 1, 2, "旧问题", "{}")
        ));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);
        stubRewind(2, 1);

        chatService.rewindTurn(SESSION_ID, USER_ID, "t1", ChatRewindMode.EDIT);

        verify(sessionRepository, never()).clearTitleIfMatches(anyString(), anyString());
    }

    @Test
    void rollbackToMiddleKeepsTargetAndRestoresNextTurnStateBefore() {
        AiChatSessionRecord session = session(5, "{\"step\":2}", "旧问题");
        List<AiChatTurnRecord> turns = new LinkedList<>(List.of(
                turn("t1", 1, 2, "第一个问题", "{}"),
                turn("t2", 3, 4, "第二个问题", "{\"step\":1}"),
                turn("t3", 5, 6, "第三个问题", "{\"step\":2}")
        ));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);
        stubRewind(4, 2);

        AiChatRewindResult result = chatService.rewindTurn(SESSION_ID, USER_ID, "t1", ChatRewindMode.ROLLBACK_TO);

        assertEquals("第一个问题", result.getUserText());
        verify(sessionRepository).rewind(SESSION_ID, 2, "{\"step\":1}", 5, List.of("t2", "t3"));
    }

    @Test
    void rollbackToLastTurnKeepsCurrentStateAndDeletesNoTurns() {
        AiChatSessionRecord session = session(6, "{\"step\":2}", "旧问题");
        List<AiChatTurnRecord> turns = new LinkedList<>(List.of(
                turn("t1", 1, 2, "第一个问题", "{}"),
                turn("t3", 5, 6, "第三个问题", "{\"step\":2}")
        ));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);
        stubRewind(0, 0);

        chatService.rewindTurn(SESSION_ID, USER_ID, "t3", ChatRewindMode.ROLLBACK_TO);

        verify(sessionRepository).rewind(SESSION_ID, 6, "{\"step\":2}", 6, Collections.emptyList());
    }

    @Test
    void rewindRejectsMissingTurn() {
        AiChatSessionRecord session = session(1, "{}", "旧问题");
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID))
                .thenReturn(new LinkedList<>(List.of(turn("t1", 1, 2, "旧问题", "{}"))));

        AppException ex = assertThrows(AppException.class,
                () -> chatService.rewindTurn(SESSION_ID, USER_ID, "not-exist", ChatRewindMode.EDIT));

        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), ex.getCode());
        verify(sessionRepository, never()).rewind(anyString(), anyInt(), anyString(), anyInt(), anyList());
    }

    @Test
    void rewindRejectsWrongOwner() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session(1, "{}", "旧问题"));

        AppException ex = assertThrows(AppException.class,
                () -> chatService.rewindTurn(SESSION_ID, "other-user", "t1", ChatRewindMode.EDIT));

        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), ex.getCode());
        assertEquals("无权操作该会话", ex.getInfo());
    }

    @Test
    @SuppressWarnings("unchecked")
    void rewindRejectsWhenSessionIsGenerating() {
        Map<String, Boolean> activeSessions =
                (Map<String, Boolean>) ReflectionTestUtils.getField(chatService, "activeSessions");
        assertNotNull(activeSessions);
        activeSessions.put(SESSION_ID, Boolean.TRUE);

        AppException ex = assertThrows(AppException.class,
                () -> chatService.rewindTurn(SESSION_ID, USER_ID, "t1", ChatRewindMode.EDIT));

        assertEquals(ResponseCode.SESSION_BUSY.getCode(), ex.getCode());
        assertEquals("会话正在生成中，暂不能回滚", ex.getInfo());
        verifyNoInteractions(sessionRepository);
    }

    @Test
    void rewindConvertsVersionConflictToSessionBusy() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session(3, "{}", "旧问题"));
        when(turnRepository.listBySessionId(SESSION_ID))
                .thenReturn(new LinkedList<>(List.of(turn("t1", 1, 2, "旧问题", "{}"))));
        when(sessionRepository.rewind(SESSION_ID, 0, "{}", 3, List.of("t1")))
                .thenThrow(new IllegalStateException("version conflict"));

        AppException ex = assertThrows(AppException.class,
                () -> chatService.rewindTurn(SESSION_ID, USER_ID, "t1", ChatRewindMode.EDIT));

        assertEquals(ResponseCode.SESSION_BUSY.getCode(), ex.getCode());
        assertEquals("会话状态已变化，请刷新后重试", ex.getInfo());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteSessionRejectsWhenSessionIsGenerating() {
        Map<String, Boolean> activeSessions =
                (Map<String, Boolean>) ReflectionTestUtils.getField(chatService, "activeSessions");
        activeSessions.put(SESSION_ID, Boolean.TRUE);

        AppException ex = assertThrows(AppException.class,
                () -> chatService.deleteSession(SESSION_ID, USER_ID));

        assertEquals(ResponseCode.SESSION_BUSY.getCode(), ex.getCode());
        assertEquals("会话正在生成中，暂不能删除", ex.getInfo());
        verifyNoInteractions(sessionRepository);
    }

    @Test
    void listTurnsReturnsTurnsForOwnerAndRejectsOtherUser() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session(1, "{}", "旧问题"));
        List<AiChatTurnRecord> turns = List.of(turn("t1", 1, 2, "旧问题", "{}"));
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);

        assertEquals(1, chatService.listTurns(SESSION_ID, USER_ID).size());

        AppException ex = assertThrows(AppException.class, () -> chatService.listTurns(SESSION_ID, "other-user"));
        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), ex.getCode());
        assertEquals("无权操作该会话", ex.getInfo());
    }

    @Test
    void listTurnsRejectsMissingSession() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(null);

        AppException ex = assertThrows(AppException.class, () -> chatService.listTurns(SESSION_ID, USER_ID));

        assertEquals(ResponseCode.ILLEGAL_PARAMETER.getCode(), ex.getCode());
        assertEquals("会话不存在或已删除", ex.getInfo());
        verifyNoInteractions(turnRepository);
    }

    @Test
    void rewindWithRestoreFilesRestoresFilesForRemovedTurns() {
        AiChatSessionRecord session = session(4, "{}", "旧问题");
        List<AiChatTurnRecord> turns = new LinkedList<>(List.of(
                turn("t1", 1, 2, "第一个问题", "{}"),
                turn("t2", 3, 4, "第二个问题", "{}")
        ));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);
        stubRewind(4, 2);
        AiChatFileRestoreResult fileRestore = AiChatFileRestoreResult.builder()
                .restoredCount(1).deletedCount(0).skippedCount(0).failedCount(0).build();
        when(toolFileBackupService.restoreForRemovedTurns(SESSION_ID, List.of("t1", "t2")))
                .thenReturn(fileRestore);

        AiChatRewindResult result = chatService.rewindTurn(
                SESSION_ID, USER_ID, "t1", ChatRewindMode.EDIT, true);

        assertNotNull(result.getFileRestore());
        assertEquals(1, result.getFileRestore().getRestoredCount());
        verify(toolFileBackupService).restoreForRemovedTurns(SESSION_ID, List.of("t1", "t2"));
    }

    @Test
    void rewindWithoutRestoreFilesDoesNotTouchBackupService() {
        AiChatSessionRecord session = session(2, "{}", "旧问题");
        List<AiChatTurnRecord> turns = new LinkedList<>(List.of(turn("t1", 1, 2, "旧问题", "{}")));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);
        stubRewind(2, 1);

        AiChatRewindResult result = chatService.rewindTurn(SESSION_ID, USER_ID, "t1", ChatRewindMode.EDIT);

        assertNull(result.getFileRestore());
        verifyNoInteractions(toolFileBackupService);
    }

    @Test
    void rewindCapturesFileRestoreFailureWithoutFailingConversationRewind() {
        AiChatSessionRecord session = session(2, "{}", "旧问题");
        List<AiChatTurnRecord> turns = new LinkedList<>(List.of(turn("t1", 1, 2, "旧问题", "{}")));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session);
        when(turnRepository.listBySessionId(SESSION_ID)).thenReturn(turns);
        stubRewind(2, 1);
        when(toolFileBackupService.restoreForRemovedTurns(SESSION_ID, List.of("t1")))
                .thenThrow(new IllegalStateException("disk full"));

        AiChatRewindResult result = chatService.rewindTurn(
                SESSION_ID, USER_ID, "t1", ChatRewindMode.EDIT, true);

        assertNotNull(result.getFileRestore());
        assertEquals("恢复文件失败：disk full", result.getFileRestore().getErrorMessage());
    }

    @Test
    void deleteSessionCleansSessionBackups() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(session(1, "{}", "旧问题"));
        when(sessionRepository.logicalDelete(SESSION_ID)).thenReturn(true);

        chatService.deleteSession(SESSION_ID, USER_ID);

        verify(toolFileBackupService).cleanupSessionBackups(SESSION_ID);
    }

    @Test
    void rewindModeParsesKnownAndUnknownCodes() {
        assertEquals(ChatRewindMode.EDIT, ChatRewindMode.fromCode("edit"));
        assertEquals(ChatRewindMode.REGENERATE, ChatRewindMode.fromCode("regenerate"));
        assertEquals(ChatRewindMode.ROLLBACK_TO, ChatRewindMode.fromCode("rollbackTo"));
        assertNull(ChatRewindMode.fromCode("unknown"));
        assertNull(ChatRewindMode.fromCode(null));
    }

    private void stubRewind(int removedEvents, int removedTurns) {
        when(sessionRepository.rewind(anyString(), anyInt(), anyString(), anyInt(), anyList()))
                .thenReturn(AiChatRewindResult.builder()
                        .removedEventCount(removedEvents)
                        .removedTurnCount(removedTurns)
                        .build());
    }

    private static AiChatSessionRecord session(int version, String stateJson, String title) {
        return AiChatSessionRecord.builder()
                .sessionId(SESSION_ID)
                .userId(USER_ID)
                .appName("l4d2_mod_agent")
                .title(title)
                .stateJson(stateJson)
                .version(version)
                .build();
    }

    private static AiChatTurnRecord turn(String id, int userSeq, int lastSeq, String userText, String stateBeforeJson) {
        return AiChatTurnRecord.builder()
                .id(id)
                .sessionId(SESSION_ID)
                .userSeq(userSeq)
                .lastSeq(lastSeq)
                .userText(userText)
                .stateBeforeJson(stateBeforeJson)
                .status("completed")
                .build();
    }
}