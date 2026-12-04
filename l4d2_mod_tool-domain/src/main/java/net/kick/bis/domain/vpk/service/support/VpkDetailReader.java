package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：为「Mod 详情」读取 VPK 内置预览图与地图战役/章节信息。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：VpkArchive（字节级归档读取）、KeyValuesParser（mission 文本解析）。
 * 被谁调用：domain.mod 的 ModDetailService.detail。
 * 数据来源/去向：只读磁盘上的 .vpk 及其同名伴随图片，不写文件；
 *                 图片编码为 base64 data URL 后经 HTTP 返回前端展示。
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
import java.util.Base64;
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
 * 只接受通过文件头校验的 JPEG/PNG/GIF，单张上限 {@value #MAX_IMAGE_BYTES} 字节，
 * 避免把 VTF 等非网页可显示的纹理或超大图塞进 JSON。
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

    /** 预览图原始字节上限：详情接口直接返回 base64，过大的图会让响应体膨胀 */
    private static final long MAX_IMAGE_BYTES = 8L * 1024 * 1024;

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
        String previewImage = readSidecarPreview(vpkFile);
        String campaign = "";
        List<MissionChapter> chapters = List.of();
        String workshopUrl = null;
        try (VpkArchive archive = VpkArchive.open(vpkFile)) {
            if (previewImage == null) {
                previewImage = readEmbeddedPreview(archive);
            }
            MissionInfo missionInfo = readMissionInfo(archive);
            campaign = missionInfo.campaign();
            chapters = missionInfo.chapters();
            workshopUrl = readAddonUrl(archive);
        }
        return new VpkDetail(previewImage, campaign, chapters, workshopUrl);
    }

    // ==================== 预览图 ====================

    /**
     * 读取与 VPK 同名的伴随图片（社区工具常把封面放在 VPK 旁边）。
     *
     * @param vpkFile VPK 路径
     * @return data URL；没有可用图片时返回 null
     * 副作用：只读磁盘文件。
     */
    private static String readSidecarPreview(Path vpkFile) {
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
                if (size <= 0 || size > MAX_IMAGE_BYTES) {
                    continue;
                }
                String dataUrl = toDataUrl(Files.readAllBytes(candidate));
                if (dataUrl != null) {
                    return dataUrl;
                }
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
     * @return data URL；没有可用图片时返回 null
     * 副作用：读取归档内单个图片条目，不修改文件。
     */
    private static String readEmbeddedPreview(VpkArchive archive) {
        // 优先级 1：Steam 创意工坊标准缩略图 addonimage.jpg
        for (String extension : IMAGE_EXTENSIONS) {
            String dataUrl = readImageEntry(archive, archive.findByPathEnding("addonimage" + extension));
            if (dataUrl != null) {
                return dataUrl;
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
                String dataUrl = readImageEntry(archive, entry);
                if (dataUrl != null) {
                    return dataUrl;
                }
            }
        }
        // 优先级 3：根目录图片（部分整合包作者直接把封面放在 VPK 根目录）
        for (VpkArchive.Entry entry : archive.entries()) {
            String lower = entry.path().toLowerCase(Locale.ROOT);
            if (lower.contains("/") || !isImagePath(lower)) {
                continue;
            }
            String dataUrl = readImageEntry(archive, entry);
            if (dataUrl != null) {
                return dataUrl;
            }
        }
        return null;
    }

    /** 读取单个图片条目并编码；条目不存在、为空、超过上限或格式不支持时返回 null */
    private static String readImageEntry(VpkArchive archive, VpkArchive.Entry entry) {
        if (entry == null || entry.length() <= 0 || entry.length() > MAX_IMAGE_BYTES) {
            return null;
        }
        try {
            byte[] data = archive.read(entry);
            return data == null ? null : toDataUrl(data);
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

    /**
     * 图片字节 -> data URL。
     *
     * @param data 图片原始字节
     * @return data URL；空数据、超过上限或非 JPEG/PNG/GIF 时返回 null
     */
    private static String toDataUrl(byte[] data) {
        if (data == null || data.length == 0 || data.length > MAX_IMAGE_BYTES) {
            return null;
        }
        String mime = detectMime(data);
        if (mime == null) {
            return null;
        }
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(data);
    }

    /** 按文件头判断图片类型；只放行浏览器可直接渲染的 JPEG/PNG/GIF */
    private static String detectMime(byte[] data) {
        if (data.length >= 3
                && (data[0] & 0xFF) == 0xFF
                && (data[1] & 0xFF) == 0xD8
                && (data[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (data.length >= 8
                && (data[0] & 0xFF) == 0x89
                && (data[1] & 0xFF) == 0x50
                && (data[2] & 0xFF) == 0x4E
                && (data[3] & 0xFF) == 0x47) {
            return "image/png";
        }
        if (data.length >= 4
                && data[0] == 'G'
                && data[1] == 'I'
                && data[2] == 'F'
                && data[3] == '8') {
            return "image/gif";
        }
        return null;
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
