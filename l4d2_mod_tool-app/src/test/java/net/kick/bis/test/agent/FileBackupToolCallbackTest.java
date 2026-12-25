package net.kick.bis.test.agent;

/*
 * 文件职责：FileBackupToolCallback 装饰器行为测试（备份前置、透传、异常仍回填）。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、Spring AI ToolCallback/ToolContext、FileBackupToolCallback。
 */

import net.kick.bis.domain.agent.service.toolbackup.FileBackupToolCallback;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupContextKeys;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService.ToolCallBackup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * FileBackupToolCallback 单元测试。
 */
class FileBackupToolCallbackTest {

    private ToolCallback delegate;
    private ToolFileBackupService backupService;
    private FileBackupToolCallback callback;
    private ToolContext context;

    @BeforeEach
    void setUp() {
        delegate = mock(ToolCallback.class);
        backupService = mock(ToolFileBackupService.class);
        ToolDefinition definition = mock(ToolDefinition.class);
        when(definition.name()).thenReturn("writeFile");
        when(delegate.getToolDefinition()).thenReturn(definition);
        callback = new FileBackupToolCallback(delegate, backupService);
        context = new ToolContext(Map.of(
                ToolBackupContextKeys.TOOL_CONTEXT_SESSION_ID, "s1",
                ToolBackupContextKeys.TOOL_CONTEXT_TURN_ID, "t1"));
        when(backupService.prepare("s1", "t1", "writeFile", "{}")).thenReturn(ToolCallBackup.noop());
    }

    @Test
    void noopBackupJustDelegates() {
        when(delegate.call("{}", context)).thenReturn("ok");

        assertEquals("ok", callback.call("{}", context));

        verify(backupService).prepare("s1", "t1", "writeFile", "{}");
        verify(backupService, never()).complete(any(), any());
    }

    @Test
    void irreversibleCleanupToolExecutesAndRecordsUnsupportedEffect() {
        when(backupService.isIrreversibleUnsupported("writeFile")).thenReturn(true);
        when(delegate.call("{}", context)).thenReturn("ok");

        assertEquals("ok", callback.call("{}", context));

        verify(backupService).recordUnsupportedEffect("s1", "t1", "writeFile", "{}");
        verify(backupService, never()).complete(any(), any());
    }

    @Test
    void missingTurnContextSkipsBackupAndDelegates() {
        ToolContext noTurn = new ToolContext(Map.of(ToolBackupContextKeys.TOOL_CONTEXT_SESSION_ID, "s1"));
        when(delegate.call("{}", noTurn)).thenReturn("ok");

        assertEquals("ok", callback.call("{}", noTurn));

        verifyNoInteractions(backupService);
        verify(delegate).call("{}", noTurn);
    }

    @Test
    void backupPreparationFailureBlocksToolExecution() {
        when(backupService.prepare("s1", "t1", "writeFile", "{}"))
                .thenThrow(new IllegalStateException("disk full"));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> callback.call("{}", context));

        assertEquals("disk full", ex.getMessage());
        verify(delegate, never()).call(any(), any());
    }

    @Test
    void successfulCallCompletesBackup() {
        ToolCallBackup handle = mock(ToolCallBackup.class);
        when(handle.isNoop()).thenReturn(false);
        when(backupService.prepare("s1", "t1", "writeFile", "{}")).thenReturn(handle);
        when(delegate.call("{}", context)).thenReturn("ok");

        assertEquals("ok", callback.call("{}", context));

        verify(backupService).complete(handle, null);
    }

    @Test
    void failedCallCompletesBackupWithErrorAndRethrows() {
        ToolCallBackup handle = mock(ToolCallBackup.class);
        when(handle.isNoop()).thenReturn(false);
        when(backupService.prepare("s1", "t1", "writeFile", "{}")).thenReturn(handle);
        RuntimeException boom = new RuntimeException("tool failed");
        when(delegate.call("{}", context)).thenThrow(boom);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> callback.call("{}", context));

        assertSame(boom, ex);
        verify(backupService).complete(eq(handle), eq(boom));
    }
}