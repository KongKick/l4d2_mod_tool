package net.kick.bis.test.agent;

/*
 * 文件职责：ToolFileEffectRegistry 工具文件影响解析的单元测试。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、Mockito、ReflectionTestUtils、ToolFileEffectRegistry。
 */

import com.fasterxml.jackson.databind.ObjectMapper;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileEffectRegistry;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.service.IModVpkContentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 工具文件影响注册表单元测试。
 */
class ToolFileEffectRegistryTest {

    @TempDir
    Path tempDir;

    private ToolFileEffectRegistry registry;
    private IConfigStore configStore;
    private IModVpkContentService modVpkContentService;

    @BeforeEach
    void setUp() {
        registry = new ToolFileEffectRegistry();
        configStore = mock(IConfigStore.class);
        modVpkContentService = mock(IModVpkContentService.class);
        ReflectionTestUtils.setField(registry, "configStore", configStore);
        ReflectionTestUtils.setField(registry, "modVpkContentService", modVpkContentService);
        ReflectionTestUtils.setField(registry, "objectMapper", new ObjectMapper());
    }

    @Test
    void supportsOnlyWhitelistedFileTools() {
        assertTrue(registry.supports("saveConflictText"));
        assertTrue(registry.supports("replaceConflictFile"));
        assertTrue(registry.supports("commitVpkEdit"));
        assertTrue(registry.supports("saveModLoadOrder"));
        assertTrue(registry.supports("exportServerConfigFile"));
        assertTrue(registry.supports("exportModsToZip"));
        assertFalse(registry.supports("moveFileToRecycleBin"));
        assertFalse(registry.supports(null));
    }

    @Test
    void resolvesAbsoluteExportFileAndRejectsIllegalInput() {
        Path output = tempDir.resolve("settings.json").toAbsolutePath();
        List<Path> paths = registry.resolve("exportServerConfigFile",
                "{\"path\":\"" + escapeJson(output.toString()) + "\"}");
        assertEquals(List.of(output.normalize()), paths);

        assertThrows(IllegalArgumentException.class,
                () -> registry.resolve("exportServerConfigFile", "{\"path\":\"relative.json\"}"));
        assertThrows(IllegalArgumentException.class,
                () -> registry.resolve("exportModsToZip",
                        "{\"outputPath\":\"" + escapeJson(output.toString()) + "\"}"));
        assertThrows(IllegalArgumentException.class,
                () -> registry.resolve("exportModsToZip", "{}"));
        assertTrue(registry.resolve("unknownTool", "{}").isEmpty());
    }

    @Test
    void resolvesAddonListAndConflictVpkAndVpkEditSession() throws Exception {
        Path gameDir = tempDir.resolve("game");
        Path addons = gameDir.resolve("left4dead2").resolve("addons");
        Files.createDirectories(addons);
        Config config = new Config();
        config.setAddonDir(addons.toString());
        when(configStore.get()).thenReturn(config);

        assertEquals(List.of(addons.getParent().resolve("addonlist.txt").toAbsolutePath().normalize()),
                registry.resolve("saveModLoadOrder", "{}"));

        Path vpk = addons.resolve("test.vpk");
        Files.writeString(vpk, "fake");
        assertEquals(List.of(vpk.toAbsolutePath().normalize()),
                registry.resolve("saveConflictText",
                        "{\"vpkPath\":\"" + escapeJson(vpk.toAbsolutePath().toString()) + "\"}"));

        when(modVpkContentService.getEditSessionSourcePath("edit-1")).thenReturn(vpk);
        assertEquals(List.of(vpk.toAbsolutePath().normalize()),
                registry.resolve("commitVpkEdit", "{\"sessionId\":\"edit-1\"}"));
        assertThrows(IllegalStateException.class,
                () -> registry.resolve("commitVpkEdit", "{\"sessionId\":\"missing\"}"));
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\");
    }
}