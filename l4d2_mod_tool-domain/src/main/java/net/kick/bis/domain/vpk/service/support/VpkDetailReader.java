package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：为「Mod 详情」读取 VPK 内置预览图与地图战役/章节信息。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：VpkArchive（字节级归档读取）、KeyValuesParser（mission 文本解析）。
 * 被谁调用：domain.mod 的 ModDetailService.detail。
 * 数据来源/去向：只读磁盘上的 .vpk 及其同名伴随图片，不写文件；
 *                 图片可编码为 base64 data URL，或由详情预览接口按原始字节流式返回。
 * 结构说明：纯静态工具类，无实例状态，可并发调用；单次 read 只打开一次归档。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.vpk.model.valobj.MissionChapter;
import net.kick.bis.domain.vpk.model.valobj.VpkDetail;
import net.kick.bis.types.common.FileTypeConstants;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * VPK 详情读取器：预览图 + 地图信息。
 *
 * <p>预览图优先级：同名伴随图片（xxx.vpk -> xxx.jpg/png/gif）> VPK 内置 addonimage.jpg >
 * 常见预览图目录（加载画面/地图菜单/总览图）> VPK 根目录图片。
 * 只接受通过文件头校验的 JPEG/PNG/GIF；超过 {@link PreviewImageCodec#MAX_DATA_URL_BYTES}
 * 的图片在 JVM 下会缩放并转成 JPEG，避免把 VTF 等非网页可显示的纹理或超大图塞进 JSON。
 * native image 没有 AWT/ImageIO，超大图不转码：详情返回 previewAvailable=true，
 * 由 /api/v1/mods/preview 流式返回原始图片字节。
 *
 * <p>地图信息只解析 missions/*.txt 中的标准 mission 块：战役标题取 title/DisplayTitle，
 * 章节取带 Map 字段的子块，模式取 Modes 字段（逗号分隔的原始值）。
 *
 * <p>生命周期：静态工具类（私有构造禁止实例化），非 Spring Bean。
 * <p>线程安全：只读入参 Path 与归档内容，方法内集合均为局部变量，可并发调用。
 * <p>可变状态：无。
 */
@Slf4j
public final class VpkDetailReader {

    /** mission 文本上限：正常 mission 文件只有几 KB，超过视为异常内容直接跳过 */
    private static final long MAX_MISSION_BYTES = 4L * 1024 * 1024;

    /** 支持的预览图扩展名，顺序即优先级 */
    private static final String[] IMAGE_EXTENSIONS = {
            FileTypeConstants.jpg(),
            FileTypeConstants.jpeg(),
            FileTypeConstants.png(),
            FileTypeConstants.gif()
    };

    private VpkDetailReader() {
    }

    /**
     * 读取 VPK 的详情补充信息。
     *
     * @param vpkFile 磁盘上的 .vpk 文件路径
     * @return 预览图 data URL（可能为 null）+ 战役名 + 章节列表（无地图信息时为空）
     * @throws IOException 归档无法打开或目录树损坏时抛出
     * 副作用：只读打开 VPK 与同名伴随图片，不修改任何文件。
     */
    public static VpkDetail read(Path vpkFile) throws IOException {
        // 伴随图片在 VPK 外，先查；命中后无需再读归档内的预览图
        byte[] previewBytes = readSidecarPreview(vpkFile);
        String previewImage = previewBytes == null ? null : PreviewImageCodec.toDataUrl(previewBytes);
        boolean previewAvailable = previewBytes != null;
        String campaign = "";
        List<MissionChapter> chapters = List.of();
        String workshopUrl = null;
        try (VpkArchive archive = VpkArchive.open(vpkFile)) {
            if (previewBytes == null) {
                previewBytes = readEmbeddedPreview(archive);
                previewAvailable = previewBytes != null;
                previewImage = previewBytes == null ? null : PreviewImageCodec.toDataUrl(previewBytes);
            }
            MissionInfo missionInfo = readMissionInfo(archive);
            campaign = missionInfo.campaign();
            chapters = missionInfo.chapters();
            workshopUrl = readAddonUrl(archive);
        }
        return new VpkDetail(previewImage, previewAvailable, campaign, chapters, workshopUrl);
    }

    /**
     * 只读取原始预览图字节，不做任何解码/缩放。
     *
     * <p>供详情预览接口按需返回图片；与 {@link #read} 分离，避免把超大图塞进详情 JSON。
     * 优先级与详情一致：同名伴随图片 > VPK 内置 addonimage > 常见预览目录 > 根目录图片。
     *
     * @param vpkFile 磁盘上的 .vpk 文件路径
     * @return 原始 JPEG/PNG/GIF 字节；没有可用预览图时返回 null
     * @throws IOException 归档无法打开或目录树损坏时抛出
     * 副作用：只读打开 VPK 与同名伴随图片，不修改任何文件。
     */
    public static byte[] readPreviewBytes(Path vpkFile) throws IOException {
        byte[] sidecar = readSidecarPreview(vpkFile);
        if (sidecar != null) {
            return sidecar;
        }
        try (VpkArchive archive = VpkArchive.open(vpkFile)) {
            return readEmbeddedPreview(archive);
        }
    }

    // ==================== 预览图 ====================

    /**
     * 读取与 VPK 同名的伴随图片（社区工具常把封面放在 VPK 旁边）。
     *
     * @param vpkFile VPK 路径
     * @return 原始图片字节；没有可用图片时返回 null
     * 副作用：只读磁盘文件。
     */
    private static byte[] readSidecarPreview(Path vpkFile) {
        Path parent = vpkFile.getParent();
        if (parent == null) {
            return null;
        }
        String name = vpkFile.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String baseName = dot > 0 ? name.substring(0, dot) : name;
        for (String extension : IMAGE_EXTENSIONS) {
            Path candidate = parent.resolve(baseName + extension);
            if (!Files.isRegularFile(candidate)) {
                continue;
            }
            try {
                long size = Files.size(candidate);
                if (size <= 0 || size > PreviewImageCodec.MAX_SOURCE_BYTES) {
                    continue;
                }
                byte[] data = Files.readAllBytes(candidate);
                if (PreviewImageCodec.detectMime(data) == null) {
                    continue;
                }
                return data;
            } catch (IOException e) {
                log.debug("读取伴随预览图失败: {}", candidate, e);
            }
        }
        return null;
    }

    /**
     * 从归档内部读取预览图：addonimage > 常见预览目录 > 根目录图片。
     *
     * @param archive 已打开的 VPK 归档
     * @return 原始图片字节；没有可用图片时返回 null
     * 副作用：读取归档内单个图片条目，不修改文件。
     */
    private static byte[] readEmbeddedPreview(VpkArchive archive) {
        // 优先级 1：Steam 创意工坊标准缩略图 addonimage.jpg
        for (String extension : IMAGE_EXTENSIONS) {
            byte[] data = readImageEntry(archive, archive.findByPathEnding("addonimage" + extension));
            if (data != null) {
                return data;
            }
        }
        // 优先级 2：加载画面、地图菜单图、总览图
        for (VpkArchive.Entry entry : archive.entries()) {
            String lower = entry.path().toLowerCase(Locale.ROOT);
            if (!isImagePath(lower)) {
                continue;
            }
            if (lower.contains("materials/vgui/loadingscreen")
                    || lower.contains("materials/vgui/maps/menu/")
                    || lower.contains("resource/overviews/")) {
                byte[] data = readImageEntry(archive, entry);
                if (data != null) {
                    return data;
                }
            }
        }
        // 优先级 3：根目录图片（部分整合包作者直接把封面放在 VPK 根目录）
        for (VpkArchive.Entry entry : archive.entries()) {
            String lower = entry.path().toLowerCase(Locale.ROOT);
            if (lower.contains("/") || !isImagePath(lower)) {
                continue;
            }
            byte[] data = readImageEntry(archive, entry);
            if (data != null) {
                return data;
            }
        }
        return null;
    }

    /** 读取单个图片条目；条目不存在、为空、超过源文件上限或格式不支持时返回 null */
    private static byte[] readImageEntry(VpkArchive archive, VpkArchive.Entry entry) {
        if (entry == null || entry.length() <= 0 || entry.length() > PreviewImageCodec.MAX_SOURCE_BYTES) {
            return null;
        }
        try {
            byte[] data = archive.read(entry);
            return data == null || PreviewImageCodec.detectMime(data) == null ? null : data;
        } catch (IOException e) {
            log.debug("读取 VPK 预览图失败: {}", entry.path(), e);
            return null;
        }
    }

    /**
     * 读取 addoninfo 中的 addonURL0（作者填写的工坊/发布页链接）。
     *
     * @param archive 已打开的 VPK 归档
     * @return http(s) 链接；缺失或格式不支持时返回 null
     * 副作用：读取归档内 addoninfo.txt，不修改文件。
     */
    private static String readAddonUrl(VpkArchive archive) {
        VpkArchive.Entry entry = archive.findByPathEnding("addoninfo" + FileTypeConstants.txt());
        if (entry == null || entry.length() <= 0 || entry.length() > MAX_MISSION_BYTES) {
            return null;
        }
        try {
            byte[] data = archive.read(entry);
            if (data == null || data.length == 0) {
                return null;
            }
            String url = trimToNull(KeyValuesParser.parse(data).findValue("addonurl0"));
            if (url == null) {
                return null;
            }
            String lower = url.toLowerCase(Locale.ROOT);
            return lower.startsWith("http://") || lower.startsWith("https://") ? url : null;
        } catch (Exception e) {
            log.debug("addoninfo 链接解析失败: {}", entry.path(), e);
            return null;
        }
    }

    // ==================== 地图信息 ====================
    /**
     * 解析归档内所有 mission 文件，合并战役名与章节（同一章节代码只保留首次出现的记录）。
     *
     * @param archive 已打开的 VPK 归档
     * @return 战役名（多个用 " / " 连接）与章节列表；没有 mission 时返回空结果
     * 副作用：读取归档内 mission 文本，不修改文件。
     */
    private static MissionInfo readMissionInfo(VpkArchive archive) {
        Set<String> campaignTitles = new LinkedHashSet<>();
        Map<String, MissionChapter> chapters = new LinkedHashMap<>();
        for (VpkArchive.Entry entry : archive.entries()) {
            String lower = entry.path().toLowerCase(Locale.ROOT);
            boolean missionFile = (lower.contains("missions/") || lower.contains("mission"))
                    && lower.endsWith(FileTypeConstants.txt());
            if (!missionFile || entry.length() > MAX_MISSION_BYTES) {
                continue;
            }
            try {
                byte[] data = archive.read(entry);
                if (data == null || data.length == 0) {
                    continue;
                }
                collectMission(data, campaignTitles, chapters);
            } catch (Exception e) {
                // mission 文件损坏不应影响详情其余字段，跳过即可
                log.debug("mission 解析失败: {}", entry.path(), e);
            }
        }
        return new MissionInfo(String.join(" / ", campaignTitles), new ArrayList<>(chapters.values()));
    }

    /** 解析单个 mission 文本，把战役名与章节累加到入参集合 */
    private static void collectMission(
            byte[] data,
            Set<String> campaignTitles,
            Map<String, MissionChapter> chapters) {
        KeyValuesParser.Node root = KeyValuesParser.parse(data);
        KeyValuesParser.Node mission = root.child("mission");
        if (mission == null) {
            return;
        }
        String campaignTitle = firstNonBlank(
                valueOf(mission.child("title")),
                valueOf(mission.child("displaytitle")));
        if (campaignTitle != null) {
            campaignTitles.add(campaignTitle);
        }
        // 标准战役：章节直接挂在 mission 下，模式由章节自身的 Modes 字段给出
        for (KeyValuesParser.Node node : mission.children()) {
            if (node.child("map") != null) {
                addChapter(node, splitModes(valueOf(node.child("modes"))), chapters);
            }
        }
        // 部分自定义地图：章节按模式分组在 mission.modes.<coop|versus|...>.<序号> 内
        KeyValuesParser.Node modesBlock = mission.child("modes");
        if (modesBlock != null) {
            for (Map.Entry<String, KeyValuesParser.Node> modeEntry : modesBlock.entries().entrySet()) {
                for (KeyValuesParser.Node node : modeEntry.getValue().children()) {
                    if (node.child("map") != null) {
                        addChapter(node, List.of(modeEntry.getKey()), chapters);
                    }
                }
            }
        }
    }

    /** 累加一个章节；同一章节出现在多个模式时只保留首条记录并合并模式 */
    private static void addChapter(
            KeyValuesParser.Node node,
            List<String> modes,
            Map<String, MissionChapter> chapters) {
        String code = trimToNull(valueOf(node.child("map")));
        if (code == null) {
            return;
        }
        String title = firstNonBlank(valueOf(node.child("displayname")), code);
        MissionChapter existing = chapters.get(code);
        if (existing == null) {
            chapters.put(code, new MissionChapter(code, title, List.copyOf(modes)));
            return;
        }
        Set<String> merged = new LinkedHashSet<>(existing.getModes());
        merged.addAll(modes);
        chapters.put(code, new MissionChapter(existing.getCode(), existing.getTitle(), List.copyOf(merged)));
    }

    /** 拆分逗号分隔的模式列表，去空去重并保持顺序 */
    private static List<String> splitModes(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        Set<String> modes = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String mode = part.trim();
            if (!mode.isEmpty()) {
                modes.add(mode);
            }
        }
        return List.copyOf(modes);
    }

    // ==================== 工具方法 ====================

    private static boolean isImagePath(String lowerPath) {
        for (String extension : IMAGE_EXTENSIONS) {
            if (lowerPath.endsWith(extension)) {
                return true;
            }
        }
        return false;
    }

    private static String valueOf(KeyValuesParser.Node node) {
        return node == null ? null : node.value();
    }

    private static String firstNonBlank(String first, String second) {
        String firstTrimmed = trimToNull(first);
        return firstTrimmed != null ? firstTrimmed : trimToNull(second);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 单个 VPK 的 mission 汇总，仅作为本类内部的一次性结果 */
    private record MissionInfo(String campaign, List<MissionChapter> chapters) {
    }
}
