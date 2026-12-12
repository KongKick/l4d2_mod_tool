package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.ToolConfigResponseDTO;
import net.kick.bis.api.dto.ToolGameDirHistoryDTO;
import net.kick.bis.api.dto.ToolModDirDTO;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.model.valobj.GameDirHistoryEntry;
import net.kick.bis.types.common.GamePathSupport;
import net.kick.bis.types.enums.ModLocationEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 本地工具配置 领域模型 → API DTO 的映射。
 */
@Component
public class ToolConfigDtoConverter {

    /** 配置 → 响应 DTO；null 入参返回 null */
    public ToolConfigResponseDTO toResponseDTO(Config config) {
        if (config == null) {
            return null;
        }
        ToolConfigResponseDTO dto = new ToolConfigResponseDTO();
        BeanUtils.copyProperties(config, dto, "gameDirHistory");
        // API Key 只回传“是否已设置”，不回传明文
        dto.setWorkshopTranslateCustomApiKeySet(
                StringUtils.isNotBlank(config.getWorkshopTranslateCustomApiKey()));
        dto.setGameDirHistory(buildGameDirHistory(config.getGameDirHistory()));
        dto.setModDirs(buildModDirs(config.getAddonDir()));
        String autoExe = GamePathSupport.resolveExecutable(config.getGameDir());
        boolean customExe = StringUtils.isNotBlank(config.getGameExe())
                && GamePathSupport.isUnderDirectory(config.getGameDir(), config.getGameExe());
        Path selectedExe = customExe
                ? GamePathSupport.toAbsolutePath(config.getGameExe())
                : null;
        String effectiveExe = selectedExe == null ? autoExe : selectedExe.toString();
        dto.setGameExe(effectiveExe);
        dto.setGameExeCustom(customExe);
        dto.setGameExeExists(GamePathSupport.isLaunchableFile(effectiveExe));
        return dto;
    }

    /** 领域历史项 → API 历史项；List 嵌套对象必须逐项映射，不能交给 BeanUtils */
    private List<ToolGameDirHistoryDTO> buildGameDirHistory(List<GameDirHistoryEntry> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        return history.stream()
                .filter(entry -> entry != null)
                .map(entry -> new ToolGameDirHistoryDTO(entry.getPath(), entry.getSelectedAt()))
                .toList();
    }

    /**
     * 把 addons 根目录展开为设置页展示的三个 Mod 目录。
     *
     * <p>这里只做路径拼接，不访问磁盘；目录是否存在由扫描接口按实际结果处理。
     */
    private List<ToolModDirDTO> buildModDirs(String addonDir) {
        if (StringUtils.isBlank(addonDir)) {
            return List.of();
        }
        try {
            Path addons = Paths.get(addonDir);
            return List.of(
                    new ToolModDirDTO(ModLocationEnum.ROOT.getValue(), addons.toString()),
                    new ToolModDirDTO(
                            ModLocationEnum.DISABLED.getValue(),
                            addons.resolve(ModLocationEnum.DISABLED.getValue()).toString()),
                    new ToolModDirDTO(
                            ModLocationEnum.WORKSHOP.getValue(),
                            addons.resolve(ModLocationEnum.WORKSHOP.getValue()).toString()));
        } catch (InvalidPathException e) {
            return List.of();
        }
    }
}
