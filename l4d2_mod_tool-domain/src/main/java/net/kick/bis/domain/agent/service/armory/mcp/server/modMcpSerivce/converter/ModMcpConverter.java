package net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.converter;

import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.valobj.McpModEntity;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.ModMeta;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/*
 * 文件职责：ModEntity → 给 AI 看的 McpModEntity 精简视图。
 * 为什么不用 BeanUtils.copyProperties：枚举转中文、字节转 MB、时间戳转格式化文本都需要显式转换，
 * 反射拷贝遇到类型不一致只会静默跳过，出错难排查。
 */
public final class ModMcpConverter {

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private ModMcpConverter() {
    }

    /**
     * 把领域实体转换为 AI 工具返回用的精简视图。
     *
     * @param mod 领域实体，可为 null
     * @return 精简视图；入参为 null 时返回 null
     */
    public static McpModEntity toMcpModEntity(ModEntity mod) {
        if (mod == null) {
            return null;
        }
        McpModEntity entity = new McpModEntity();
        entity.setFileName(mod.getFileName());
        entity.setLocation(mod.getLocation() == null ? null : mod.getLocation().getDesc());
        entity.setEnabled(mod.isEnabled());
        entity.setSizeMb(Math.round(mod.getFileSize() / 1048576.0 * 100) / 100.0);
        entity.setLastModified(formatTime(mod.getLastModified()));

        ModMeta meta = mod.getMeta();
        if (meta != null) {
            String title = meta.getTitle();
            entity.setTitle(title == null || title.isBlank() ? mod.getFileName() : title);
            entity.setPrimaryTag(blankToNull(meta.getPrimaryTag()));
            entity.setSecondaryTags(meta.getSecondaryTags() == null || meta.getSecondaryTags().isEmpty()
                    ? null : meta.getSecondaryTags());
            entity.setAuthor(blankToNull(meta.getAuthor()));
            entity.setVersion(blankToNull(meta.getVersion()));
            entity.setParseError(blankToNull(meta.getParseError()));
        } else {
            entity.setTitle(mod.getFileName());
        }

        WorkshopMeta workshop = mod.getWorkshopMeta();
        if (workshop != null) {
            entity.setWorkshopId(workshop.getWorkshopId());
            entity.setWorkshopHasUpdate(mod.isWorkshopHasUpdate());
        }
        return entity;
    }

    private static String formatTime(long epochMs) {
        return epochMs <= 0 ? null : TIME_FMT.format(Instant.ofEpochMilli(epochMs));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}