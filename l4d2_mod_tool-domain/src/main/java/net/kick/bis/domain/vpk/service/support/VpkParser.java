package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：从 .vpk 归档内容推断 Mod 的一级/二级标签，并读取 addoninfo.txt 元数据。
 * 所属领域：mod（Mod 管理），与 AI agent 装配无关。
 * 关键依赖：VpkArchive（字节级归档读取）、KeyValuesParser（addoninfo/mission 文本解析）。
 * 被谁调用：ModManageService.toInfo（列表扫描时逐文件调用 parse）；
 *           trigger 模块 ConflictService（冲突检测时调用 index，只取内部路径与标题）。
 * 数据来源/去向：只读磁盘上的 .vpk，不写文件、不改文件名；结果返回给调用方（ModManageService 转成 ModMeta），经 HTTP 接口返回前端。
 * 结构说明：纯静态工具类，无实例状态；所有规则表为不可变 List 常量，可并发调用。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.vpk.model.valobj.AddonInfo;
import net.kick.bis.domain.vpk.model.valobj.KeywordTag;
import net.kick.bis.domain.vpk.model.valobj.VpkSummary;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.common.StrConstants;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * VPK 内容识别器：推断一级标签与二级标签
 *
 * 1. 一级标签优先级：地图(.bsp) > 人物 > 武器 > 其他
 * 2. 二级标签按一级类型分别识别：
 *    - 地图：读取 missions/*.txt 中 mission 块的战役标题（如 Dead Center）
 *    - 人物：幸存者（Ellis/Nick/Coach…）、感染者（tank/witch/uncommon_infected…）
 *    - 武器：优先匹配 addoninfo 标题/描述，其次按内部文件路径匹配（AK47/武士刀…）
 * 3. 本类只做自动识别；用户自定义标签由调用方存入本地标签索引，不改写文件名
 *
 * 关键约定：界面/HUD 资源（materials/vgui/、scripts/…）不能作为角色证据，
 * 否则纯界面 Mod 会被误判成人物 —— 主标签判定与二级标签提取共用同一口径。
 *
 * <p>职责边界：只做“内容识别”，不做文件移动/改名，也不落库；标签持久化由调用方负责。
 * <p>生命周期：静态工具类（私有构造禁止实例化），不注册为 Spring Bean。
 * <p>线程安全：只读入参 Path 与不可变规则表，方法内集合均为局部变量，可并发调用。
 * <p>可变状态：无。
 */
@Slf4j
public final class VpkParser {

    public static final String TYPE_MAP = "地图";
    public static final String TYPE_CHARACTER = "人物";
    public static final String TYPE_WEAPON = "武器";
    public static final String TYPE_OTHER = "其他";

    /** 界面/HUD 资源目录：这些目录必然引用角色名，不能作为角色证据 */
    private static final String[] UI_ASSET_ROOTS = {
            "materials/vgui/", "materials/sprites/", "resource/", "scripts/", "particles/", "sound/ui/"
    };

    /** 触发角色识别的最外层关键词 */
    private static final String[] CHARACTER_KEYWORDS = {"survivor", "infected", "zombie"};

    private static final Pattern SCAR_PATTERN = Pattern.compile("\\bscar\\b");

    private VpkParser() {
    }

    // ==================== 幸存者 / 感染者规则 ====================

    private static final List<KeywordTag> SURVIVOR_SPECIAL = List.of(
            new KeywordTag("bill_death", "BillDeathPose"),
            new KeywordTag("bill_corpse", "BillDeathPose"),
            new KeywordTag("francis_light", "FrancisLight"),
            new KeywordTag("francis_flashlight", "FrancisLight"),
            new KeywordTag("zoey_light", "ZoeyLight"),
            new KeywordTag("zoey_flashlight", "ZoeyLight")
    );

    private static final List<KeywordTag> SURVIVORS = List.of(
            new KeywordTag("bill", "Bill"),
            new KeywordTag("namvet", "Bill"),
            new KeywordTag("francis", "Francis"),
            new KeywordTag("biker", "Francis"),
            new KeywordTag("louis", "Louis"),
            new KeywordTag("manager", "Louis"),
            new KeywordTag("zoey", "Zoey"),
            new KeywordTag("teenangst", "Zoey"),
            new KeywordTag("coach", "Coach"),
            new KeywordTag("ellis", "Ellis"),
            new KeywordTag("mechanic", "Ellis"),
            new KeywordTag("nick", "Nick"),
            new KeywordTag("gambler", "Nick"),
            new KeywordTag("rochelle", "Rochelle"),
            new KeywordTag("producer", "Rochelle")
    );

    private static final List<KeywordTag> SPECIAL_INFECTED = List.of(
            new KeywordTag("tank", "tank"),
            new KeywordTag("hulk", "tank"),
            new KeywordTag("witch", "witch"),
            new KeywordTag("hunter", "hunter"),
            new KeywordTag("smoker", "smoker"),
            new KeywordTag("boomer", "boomer"),
            new KeywordTag("charger", "charger"),
            new KeywordTag("jockey", "jockey"),
            new KeywordTag("spitter", "spitter")
    );

    private static final List<KeywordTag> UNCOMMON_INFECTED = List.of(
            new KeywordTag("uncommon", "uncommon_infected"),
            new KeywordTag("ceda", "uncommon_infected"),
            new KeywordTag("clown", "uncommon_infected"),
            new KeywordTag("mud", "uncommon_infected"),
            new KeywordTag("roadcrew", "uncommon_infected"),
            new KeywordTag("jimmy", "uncommon_infected"),
            new KeywordTag("riot", "uncommon_infected"),
            new KeywordTag("fallen", "uncommon_infected")
    );

    private static final List<KeywordTag> COMMON_INFECTED = List.of(
            new KeywordTag("zombie", "common"),
            new KeywordTag("infected", "common"),
            new KeywordTag("common", "common")
    );

    // ==================== 武器规则 ====================

    private static final List<KeywordTag> WEAPON_METADATA_RULES = List.of(
            // 步枪
            new KeywordTag("ak47", "AK47"),
            new KeywordTag("ak-47", "AK47"),
            new KeywordTag("m16", "M16"),
            new KeywordTag("sg552", "sg552"),
            new KeywordTag("scar", "三连发"),
            new KeywordTag("combat rifle", "三连发"),
            new KeywordTag("combat-rifle", "三连发"),
            new KeywordTag("desert rifle", "三连发"),
            new KeywordTag("desert-rifle", "三连发"),
            new KeywordTag("m60", "M60"),
            // 冲锋枪
            new KeywordTag("uzi", "乌兹"),
            new KeywordTag("silenced smg", "消音"),
            new KeywordTag("silenced-smg", "消音"),
            new KeywordTag("mac 10", "消音"),
            new KeywordTag("mac-10", "消音"),
            new KeywordTag("mac10", "消音"),
            new KeywordTag("mp5", "MP5"),
            // 狙击枪
            new KeywordTag("hunting rifle", "猎枪"),
            new KeywordTag("hunting-rifle", "猎枪"),
            new KeywordTag("mini14", "猎枪"),
            new KeywordTag("military sniper", "军狙"),
            new KeywordTag("military-sniper", "军狙"),
            new KeywordTag("scout", "鸟狙"),
            new KeywordTag("awp", "大狙"),
            // 霰弹枪
            new KeywordTag("chrome", "铁喷"),
            new KeywordTag("pump shotgun", "木喷"),
            new KeywordTag("pump-shotgun", "木喷"),
            new KeywordTag("auto shotgun", "一代连喷"),
            new KeywordTag("auto-shotgun", "一代连喷"),
            new KeywordTag("autoshotgun", "一代连喷"),
            new KeywordTag("spas", "二代连喷"),
            // 手枪
            new KeywordTag("magnum", "马格南"),
            new KeywordTag("desert eagle", "马格南"),
            new KeywordTag("desert-eagle", "马格南"),
            new KeywordTag("glock", "小手枪"),
            new KeywordTag("p220", "小手枪"),
            new KeywordTag("pistol", "小手枪"),
            // 发射器
            new KeywordTag("grenade launcher", "榴弹"),
            new KeywordTag("grenade-launcher", "榴弹"),
            // 近战武器
            new KeywordTag("machete", "砍刀"),
            new KeywordTag("katana", "武士刀"),
            new KeywordTag("baseball bat", "棒球棍"),
            new KeywordTag("knife", "匕首"),
            new KeywordTag("chainsaw", "电锯"),
            new KeywordTag("crowbar", "撬棍"),
            new KeywordTag("fireaxe", "消防斧"),
            new KeywordTag("frying pan", "平底锅"),
            new KeywordTag("guitar", "吉他"),
            new KeywordTag("cricket bat", "板球拍"),
            new KeywordTag("tonfa", "警棍"),
            new KeywordTag("nightstick", "警棍"),
            new KeywordTag("golf club", "高尔夫球杆"),
            new KeywordTag("shovel", "铁铲"),
            new KeywordTag("pitchfork", "草叉")
    );

    /** 路径规则：顺序即优先级，具体型号必须排在笼统关键词之前 */
    private static final List<KeywordTag> WEAPON_PATH_RULES = List.of(
            new KeywordTag("w_desert_eagle", "马格南"),
            // 步枪
            new KeywordTag("ak47", "AK47"),
            new KeywordTag("desert_rifle", "三连发"),
            new KeywordTag("desert", "三连发"),
            new KeywordTag("m16a2", "M16"),
            new KeywordTag("m16", "M16"),
            new KeywordTag("sg552", "sg552"),
            new KeywordTag("m60", "M60"),
            // 狙击枪
            new KeywordTag("awp", "大狙"),
            new KeywordTag("sniper_military", "军狙"),
            new KeywordTag("sniper_a", "军狙"),
            new KeywordTag("hunting_rifle", "猎枪"),
            new KeywordTag("w_sniper_mini14", "猎枪"),
            new KeywordTag("sniper_scout", "鸟狙"),
            // 霰弹枪：spas 必须先于 autoshotgun，w_shotgun 最后
            new KeywordTag("chrome", "铁喷"),
            new KeywordTag("m1014", "铁喷"),
            new KeywordTag("spas", "二代连喷"),
            new KeywordTag("autoshotgun", "一代连喷"),
            new KeywordTag("w_shotgun", "木喷"),
            // 冲锋枪
            new KeywordTag("uzi", "乌兹"),
            new KeywordTag("smg_a", "消音"),
            new KeywordTag("smg_silenced", "消音"),
            new KeywordTag("mp5", "MP5"),
            // 手枪
            new KeywordTag("magnum", "马格南"),
            new KeywordTag("w_pistol_glock", "小手枪"),
            new KeywordTag("pistol_glock", "小手枪"),
            new KeywordTag("w_pistol_b", "小手枪"),
            // 发射器
            new KeywordTag("grenade_launcher", "榴弹"),
            // 近战武器
            new KeywordTag("machete", "砍刀"),
            new KeywordTag("katana", "武士刀"),
            new KeywordTag("baseball_bat", "棒球棍"),
            new KeywordTag("w_bat", "棒球棍"),
            new KeywordTag("knife", "匕首"),
            new KeywordTag("chainsaw", "电锯"),
            new KeywordTag("crowbar", "撬棍"),
            new KeywordTag("fireaxe", "消防斧"),
            new KeywordTag("frying_pan", "平底锅"),
            new KeywordTag("electric_guitar", "吉他"),
            new KeywordTag("w_guitar", "吉他"),
            new KeywordTag("cricket_bat", "板球拍"),
            new KeywordTag("tonfa", "警棍"),
            new KeywordTag("golf_club", "高尔夫球杆"),
            new KeywordTag("shovel", "铁铲"),
            new KeywordTag("pitchfork", "草叉")
    );

    private static final String[] WEAPON_CONTENT_EXTENSIONS = {
            FileTypeConstants.mdl(),
            FileTypeConstants.vmt(),
            FileTypeConstants.vtf(),
            FileTypeConstants.wav(),
            FileTypeConstants.mp3()
    };

    // ==================== 主入口 ====================

    /**
     * 解析 VPK 内容：推断一级/二级标签，并读取 addoninfo 元数据。
     *
     * @param file 磁盘上的 .vpk 文件路径
     * @return 版本、条目数、一级/二级标签与 addoninfo 元数据（缺失字段为空串）
     * @throws IOException 文件不存在、魔数/版本非法或目录树损坏时抛出
     * 副作用：只读打开文件并逐条目解码（可能读取内部 addoninfo/mission 文本），不修改文件。
     */
    public static VpkSummary parse(Path file) throws IOException {
        try (VpkArchive archive = VpkArchive.open(file)) {
            List<VpkArchive.Entry> entries = archive.entries();
            // TODO(重构): 这里已持有 entries，detectMapTags 又通过 archive.entries() 二次遍历并逐个读取内部文件；
            // 列表接口会对每个 VPK 重复走两遍目录树，建议统一基于 entries 做单次遍历（或直接复用 index 的结果）。
            // addoninfo 是 Mod 的元数据（标题/作者/版本/描述），先解析供展示和武器识别共用
            AddonInfo addonInfo = readAddonInfo(archive);
            String primaryTag = determinePrimaryTag(entries);
            Set<String> secondaryTags = new LinkedHashSet<>();

            switch (primaryTag) {
                case TYPE_MAP -> detectMapTags(archive, secondaryTags);
                case TYPE_CHARACTER -> detectCharacterTags(entries, secondaryTags);
                case TYPE_WEAPON -> detectWeaponTags(entries, secondaryTags, addonInfo);
                default -> {
                    // 其他类型不识别二级标签
                }
            }

            // 标签不再解析文件名：自定义标签统一存本地索引（TagIndexStore），
            // 这样社区作者前缀（[a3]、[Necola]）不会被误判，改标签也不会动文件名
            return new VpkSummary(archive.version(), entries.size(), primaryTag, new ArrayList<>(secondaryTags),
                    addonInfo.getTitle(), addonInfo.getAuthor(), addonInfo.getVersion(), addonInfo.getDesc());
        }
    }

    /** 轻量索引：只取内部文件路径列表 + addoninfo 标题，供冲突检测使用 */
    public record VpkIndex(List<String> filePaths, String title) {
    }

    /**
     * 轻量扫描：只提取内部文件路径与标题，不推断标签（供冲突检测等不需要标签的场景使用）。
     *
     * @param file 磁盘上的 .vpk 文件路径
     * @return 内部文件相对路径列表 + addoninfo 标题
     * @throws IOException 归档无法打开或目录树损坏时抛出
     * 副作用：只读打开并读取 addoninfo.txt，不修改文件。
     */
    public static VpkIndex index(Path file) throws IOException {
        try (VpkArchive archive = VpkArchive.open(file)) {
            List<String> paths = new ArrayList<>(archive.entries().size());
            for (VpkArchive.Entry entry : archive.entries()) {
                paths.add(entry.path());
            }
            return new VpkIndex(paths, readAddonInfo(archive).getTitle());
        }
    }

    /** 读取并解析 VPK 内置的 addoninfo.txt，缺失或解析失败时返回空元数据 */
    private static AddonInfo readAddonInfo(VpkArchive archive) {
        VpkArchive.Entry entry = archive.findByPathEnding("addoninfo" + FileTypeConstants.txt());
        if (entry == null) {
            return AddonInfo.EMPTY;
        }
        try {
            byte[] data = archive.read(entry);
            if (data == null || data.length == 0) {
                return AddonInfo.EMPTY;
            }
            KeyValuesParser.Node root = KeyValuesParser.parse(data);
            return new AddonInfo(
                    trimToEmpty(root.findValue("addontitle")),
                    trimToEmpty(root.findValue("addonauthor")),
                    trimToEmpty(root.findValue("addonversion")),
                    trimToEmpty(root.findValue("addondescription")));
        } catch (Exception e) {
            log.debug("addoninfo 解析失败: {}", entry.path(), e);
            return AddonInfo.EMPTY;
        }
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    // ==================== 一级标签 ====================

    private static String determinePrimaryTag(List<VpkArchive.Entry> entries) {
        boolean hasCharacter = false;
        boolean hasWeapon = false;
        for (VpkArchive.Entry entry : entries) {
            String lower = entry.path().toLowerCase(Locale.ROOT);
            if (lower.endsWith(FileTypeConstants.bsp())) {
                return TYPE_MAP; // 地图优先级最高，命中即确定
            }
            if (isCharacterAssetPath(lower)) {
                hasCharacter = true;
            }
            if (lower.contains("models/weapons/")
                    || lower.contains("scripts/weapons/")
                    || lower.contains("materials/weapons/")) {
                hasWeapon = true;
            }
        }
        if (hasCharacter) {
            return TYPE_CHARACTER;
        }
        if (hasWeapon) {
            return TYPE_WEAPON;
        }
        return TYPE_OTHER;
    }

    /** 判断内部路径能否作为角色证据：界面/HUD 资源不算 */
    private static boolean isCharacterAssetPath(String path) {
        if (path.endsWith(FileTypeConstants.res())) {
            return false;
        }
        for (String root : UI_ASSET_ROOTS) {
            if (path.contains(root)) {
                return false;
            }
        }
        for (String segment : path.split(StrConstants.SLASH)) {
            if ("hud".equals(segment)) {
                return false;
            }
        }
        for (String keyword : CHARACTER_KEYWORDS) {
            if (path.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    // ==================== 二级标签：地图 ====================

    private static void detectMapTags(VpkArchive archive, Set<String> tags) {
        for (VpkArchive.Entry entry : archive.entries()) {
            String lower = entry.path().toLowerCase(Locale.ROOT);
            boolean missionFile = (lower.contains("missions/") || lower.contains("mission"))
                    && lower.endsWith(FileTypeConstants.txt());
            if (!missionFile) {
                continue;
            }
            try {
                byte[] data = archive.read(entry);
                if (data == null || data.length == 0) {
                    continue;
                }
                KeyValuesParser.Node root = KeyValuesParser.parse(data);
                // 只认标准的 mission 结构，避免把脚本/配置里零散的 title 键当成战役名
                KeyValuesParser.Node mission = root.child("mission");
                if (mission == null) {
                    continue;
                }
                String title = valueOf(mission.child("title"));
                if (title == null || title.isBlank()) {
                    title = valueOf(mission.child("displaytitle"));
                }
                if (title != null && !title.isBlank()) {
                    tags.add(title.trim());
                }
            } catch (Exception e) {
                log.debug("mission 解析失败: {}", entry.path(), e);
            }
        }
    }

    private static String valueOf(KeyValuesParser.Node node) {
        return node == null ? null : node.value();
    }

    // ==================== 二级标签：人物 ====================

    private static void detectCharacterTags(List<VpkArchive.Entry> entries, Set<String> tags) {
        for (VpkArchive.Entry entry : entries) {
            String lower = entry.path().toLowerCase(Locale.ROOT);
            if (!isCharacterAssetPath(lower)) {
                continue;
            }
            if (lower.contains("survivor")) {
                String tag = detectSurvivor(lower);
                if (tag != null) {
                    tags.add(tag);
                }
            }
            if (lower.contains("infected") || lower.contains("zombie")) {
                String tag = detectInfected(lower);
                if (tag != null) {
                    tags.add(tag);
                }
            }
        }
    }

    private static String detectSurvivor(String path) {
        for (KeywordTag rule : SURVIVOR_SPECIAL) {
            if (path.contains(rule.getKeyword().replace(StrConstants.UNDER_LINE, StrConstants.EMPTY)) || path.contains(rule.getKeyword())) {
                return rule.getTag();
            }
        }
        for (KeywordTag rule : SURVIVORS) {
            if (path.contains(rule.getKeyword())) {
                return rule.getTag();
            }
        }
        return null;
    }

    private static String detectInfected(String path) {
        for (KeywordTag rule : SPECIAL_INFECTED) {
            if (path.contains(rule.getKeyword())) {
                return rule.getTag();
            }
        }
        // 非常见感染者必须排在普通感染者之前，否则 common_male_ceda 会先命中 common
        for (KeywordTag rule : UNCOMMON_INFECTED) {
            if (path.contains(rule.getKeyword())) {
                return rule.getTag();
            }
        }
        for (KeywordTag rule : COMMON_INFECTED) {
            if (path.contains(rule.getKeyword())) {
                return rule.getTag();
            }
        }
        return null;
    }

    // ==================== 二级标签：武器 ====================

    private static void detectWeaponTags(List<VpkArchive.Entry> entries, Set<String> tags, AddonInfo addonInfo) {
        // 优先用 addoninfo 的标题和描述识别
        String metadata = (addonInfo.getTitle() + " " + addonInfo.getDesc()).trim();
        if (!metadata.isEmpty()) {
            String metadataTag = detectWeaponFromMetadata(metadata);
            if (metadataTag != null) {
                tags.add(metadataTag);
                return;
            }
        }
        // 回退：按内部文件路径识别，命中第一个即停止
        for (VpkArchive.Entry entry : entries) {
            String lower = entry.path().toLowerCase(Locale.ROOT);
            boolean weaponFile = false;
            for (String ext : WEAPON_CONTENT_EXTENSIONS) {
                if (lower.endsWith(ext)) {
                    weaponFile = true;
                    break;
                }
            }
            if (!weaponFile) {
                continue;
            }
            String tag = detectWeaponFromPath(lower);
            if (tag != null) {
                tags.add(tag);
                return;
            }
        }
    }

    private static String detectWeaponFromMetadata(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (KeywordTag rule : WEAPON_METADATA_RULES) {
            boolean matched;
            if ("scar".equals(rule.getKeyword())) {
                matched = SCAR_PATTERN.matcher(lower).find(); // 防止误匹配 oscar 等词
            } else {
                matched = lower.contains(rule.getKeyword());
            }
            if (matched) {
                return rule.getTag();
            }
        }
        return null;
    }

    private static String detectWeaponFromPath(String path) {
        for (KeywordTag rule : WEAPON_PATH_RULES) {
            if (path.contains(rule.getKeyword())) {
                return rule.getTag();
            }
        }
        return null;
    }
}
