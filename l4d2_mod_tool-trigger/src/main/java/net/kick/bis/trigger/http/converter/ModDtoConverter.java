package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.BatchOpResultDTO;
import net.kick.bis.api.dto.ExportZipResultDTO;
import net.kick.bis.api.dto.ModChapterDTO;
import net.kick.bis.api.dto.ModDetailResponseDTO;
import net.kick.bis.api.dto.ModImportResultDTO;
import net.kick.bis.api.dto.ModInfoResponseDTO;
import net.kick.bis.api.dto.ModLoadOrderResponseDTO;
import net.kick.bis.api.dto.MoveModsResultDTO;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.BatchOpResult;
import net.kick.bis.domain.mod.model.valobj.ModDetail;
import net.kick.bis.domain.mod.model.valobj.ModExportResult;
import net.kick.bis.domain.mod.model.valobj.ModImportResult;
import net.kick.bis.domain.mod.model.valobj.ModLoadOrder;
import net.kick.bis.domain.mod.model.valobj.ModMoveResult;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.domain.vpk.model.valobj.MissionChapter;
import net.kick.bis.domain.vpk.model.valobj.VpkDetail;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Mod 领域模型 → API DTO 的映射。
 *
 * <p>location / status 在 domain 是枚举、DTO 是字符串，统一在这里取 value；
 * 列表项的标签以标签索引为准，没有索引时回退到 VPK 自动识别结果。
 * 无状态，可由多个请求并发复用。
 */
@Component
public class ModDtoConverter {

    /**
     * 单个 Mod 列表项。
     *
     * @param mod   领域实体
     * @param entry 标签索引条目，为 null 时使用 VPK 自动识别的标签
     * @return 与 ModInfoResponseDTO 字段一致的响应对象；入参为 null 时返回 null
     */
    public ModInfoResponseDTO toModInfoDTO(ModEntity mod, TagEntry entry) {
        if (mod == null) {
            return null;
        }
        return ModInfoResponseDTO.builder()
                .fileName(mod.getFileName())
                .filePath(mod.getFilePath())
                .sizeBytes(mod.getFileSize())
                .enabled(mod.isEnabled())
                .disabled(!mod.isEnabled())
                .location(mod.getLocation().getValue())
                .lastModified(mod.getLastModified())
                .vpkVersion(mod.getVpkVersion())
                .fileCount(mod.getFileCount())
                .primaryTag(entry == null ? mod.getPrimaryTag() : entry.getPrimaryTag())
                .secondaryTags(entry == null ? mod.getSecondaryTags() : entry.getSecondaryTags())
                .hidden(entry != null && entry.isHidden())
                .title(mod.getTitle())
                .author(mod.getAuthor())
                .version(mod.getVersion())
                .desc(mod.getDescription())
                .workshopId(mod.getWorkshopId())
                .hasUpdate(mod.isWorkshopHasUpdate())
                .parseError(mod.getParseError())
                .build();
    }

    /**
     * Mod 列表：按文件名查询标签索引后逐项映射，null 元素跳过。
     *
     * @param mods      领域实体列表，可为 null
     * @param tagLookup 文件名 → 标签索引条目的查询函数，通常为 TagIndexStore::get
     * @return 与入参顺序一致的响应列表；null 入参返回空列表
     */
    public List<ModInfoResponseDTO> toModInfoDTOList(List<ModEntity> mods, Function<String, TagEntry> tagLookup) {
        List<ModInfoResponseDTO> result = new ArrayList<>();
        if (mods == null) {
            return result;
        }
        for (ModEntity mod : mods) {
            if (mod == null) {
                continue;
            }
            result.add(toModInfoDTO(mod, tagLookup.apply(mod.getFileName())));
        }
        return result;
    }

    /**
     * 单个 Mod 详情：列表字段复用列表口径（标签索引优先），再叠加预览图与地图章节。
     *
     * @param detail 领域层详情结果
     * @param entry  标签索引条目，为 null 时使用 VPK 自动识别的标签
     * @return 详情响应对象；入参为 null 时返回 null
     */
    public ModDetailResponseDTO toModDetailDTO(ModDetail detail, TagEntry entry) {
        if (detail == null || detail.getMod() == null) {
            return null;
        }
        ModEntity mod = detail.getMod();
        ModDetailResponseDTO dto = new ModDetailResponseDTO();
        dto.setFileName(mod.getFileName());
        dto.setFilePath(mod.getFilePath());
        dto.setSizeBytes(mod.getFileSize());
        dto.setEnabled(mod.isEnabled());
        dto.setDisabled(!mod.isEnabled());
        dto.setLocation(mod.getLocation().getValue());
        dto.setLastModified(mod.getLastModified());
        dto.setVpkVersion(mod.getVpkVersion());
        dto.setFileCount(mod.getFileCount());
        dto.setPrimaryTag(entry == null ? mod.getPrimaryTag() : entry.getPrimaryTag());
        dto.setSecondaryTags(entry == null ? mod.getSecondaryTags() : entry.getSecondaryTags());
        dto.setHidden(entry != null && entry.isHidden());
        dto.setTitle(mod.getTitle());
        dto.setAuthor(mod.getAuthor());
        dto.setVersion(mod.getVersion());
        dto.setDesc(mod.getDescription());
        dto.setWorkshopId(mod.getWorkshopId());
        dto.setHasUpdate(mod.isWorkshopHasUpdate());
        dto.setParseError(mod.getParseError());

        VpkDetail vpk = detail.getVpk();
        if (vpk == null) {
            dto.setChapters(new ArrayList<>());
            return dto;
        }
        dto.setPreviewImage(vpk.getPreviewImage());
        if (vpk.isPreviewAvailable()) {
            dto.setPreviewUrl("/api/v1/mods/preview?fileName="
                    + URLEncoder.encode(mod.getFileName(), StandardCharsets.UTF_8));
        }
        String workshopUrl = vpk.getWorkshopUrl();
        if ((workshopUrl == null || workshopUrl.isBlank()) && mod.getWorkshopId() != null) {
            workshopUrl = "https://steamcommunity.com/sharedfiles/filedetails/?id=" + mod.getWorkshopId();
        }
        dto.setWorkshopUrl(workshopUrl);
        String campaign = vpk.getCampaign();
        dto.setCampaign(campaign == null || campaign.isBlank() ? null : campaign);
        List<ModChapterDTO> chapters = new ArrayList<>();
        if (vpk.getChapters() != null) {
            for (MissionChapter chapter : vpk.getChapters()) {
                ModChapterDTO chapterDTO = toModChapterDTO(chapter);
                if (chapterDTO != null) {
                    chapters.add(chapterDTO);
                }
            }
        }
        dto.setChapters(chapters);
        return dto;
    }

    /** 地图章节：domain 值对象 → 响应 DTO，null 入参返回 null */
    private ModChapterDTO toModChapterDTO(MissionChapter chapter) {
        if (chapter == null) {
            return null;
        }
        return ModChapterDTO.builder()
                .code(chapter.getCode())
                .title(chapter.getTitle())
                .modes(chapter.getModes())
                .build();
    }

    /**
     * 加载顺序：领域读取结果 → 响应 DTO。
     *
     * @param order 领域层读取结果
     * @return 存在标记 + 条目顺序；入参为 null 时返回 null
     */
    public ModLoadOrderResponseDTO toModLoadOrderDTO(ModLoadOrder order) {
        if (order == null) {
            return null;
        }
        return ModLoadOrderResponseDTO.builder()
                .exists(order.isExists())
                .order(order.getNames())
                .build();
    }

    /** 单个导入结果；status 枚举 → 前端字符串 */
    public ModImportResultDTO toImportResultDTO(ModImportResult result) {        if (result == null) {
            return null;
        }
        return ModImportResultDTO.builder()
                .source(result.getSource())
                .fileName(result.getFileName())
                .status(result.getStatus() == null ? null : result.getStatus().getValue())
                .message(result.getMessage())
                .build();
    }

    /** 导入结果列表；null 入参返回空列表 */
    public List<ModImportResultDTO> toImportResultDTOList(List<ModImportResult> results) {
        List<ModImportResultDTO> result = new ArrayList<>();
        if (results == null) {
            return result;
        }
        for (ModImportResult item : results) {
            result.add(toImportResultDTO(item));
        }
        return result;
    }

    /** 批量操作单项结果；status 枚举 → 前端字符串 */
    public BatchOpResultDTO toBatchOpResultDTO(BatchOpResult result) {
        if (result == null) {
            return null;
        }
        return BatchOpResultDTO.builder()
                .fileName(result.getFileName())
                .status(result.getStatus() == null ? null : result.getStatus().getValue())
                .message(result.getMessage())
                .build();
    }

    /** 批量操作结果列表；null 入参返回空列表 */
    public List<BatchOpResultDTO> toBatchOpResultDTOList(List<BatchOpResult> results) {
        List<BatchOpResultDTO> result = new ArrayList<>();
        if (results == null) {
            return result;
        }
        for (BatchOpResult item : results) {
            result.add(toBatchOpResultDTO(item));
        }
        return result;
    }

    /**
     * 导出 ZIP 结果：domain 值对象 → 响应 DTO。
     *
     * @param result 领域层导出结果
     * @return 输出路径与写入统计；入参为 null 时返回 null
     */
    public ExportZipResultDTO toExportZipResultDTO(ModExportResult result) {
        if (result == null) {
            return null;
        }
        return ExportZipResultDTO.builder()
                .outputPath(result.getOutputPath())
                .totalFiles(result.getTotalFiles())
                .exportedFiles(result.getExportedFiles())
                .build();
    }

    /**
     * 移动 Mod 结果：domain 值对象 → 响应 DTO。
     *
     * @param result 领域层移动结果
     * @return 成功/失败计数与失败说明；入参为 null 时返回 null
     */
    public MoveModsResultDTO toMoveModsResultDTO(ModMoveResult result) {
        if (result == null) {
            return null;
        }
        return MoveModsResultDTO.builder()
                .successCount(result.getSuccessCount())
                .failCount(result.getFailCount())
                .errors(result.getErrors())
                .build();
    }
}
